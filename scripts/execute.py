#!/usr/bin/env python3
"""
Harness execute.py — 구조화된 step 순차 실행기.

Usage:
    python3 scripts/execute.py <task-name> [options]
    python3 scripts/execute.py <task-name> status
    python3 scripts/execute.py <task-name> next
    python3 scripts/execute.py <task-name> retry
    python3 scripts/execute.py <task-name> reset <step-id>
    python3 scripts/execute.py <task-name> complete <step-id> [--summary "..."]

Options:
    --push      모든 step 성공 후 git push origin <branch>
    --dry-run   실제 실행 없이 다음 step 정보만 출력
    --no-claude Claude CLI 호출 없이 metadata만 관리 (수동 실행 모드)

Phases:
    A-D는 /harness 슬래시 명령으로 처리됨.
    본 스크립트는 Phase E (실행)만 담당.

Python 3.10+, 표준 라이브러리만 사용.
"""

from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
import time
from datetime import datetime, timezone
from pathlib import Path

# ----------------------------------------------------------------------
# 상수
# ----------------------------------------------------------------------

PROJECT_ROOT = Path(__file__).resolve().parent.parent
PHASES_DIR = PROJECT_ROOT / "phases"
MAX_RETRIES = 3
BRANCH_PREFIX = "feat/"
STATE_PENDING = "pending"
STATE_IN_PROGRESS = "in_progress"
STATE_COMPLETED = "completed"
STATE_ERROR = "error"
STATE_BLOCKED = "blocked"

# ----------------------------------------------------------------------
# 유틸리티
# ----------------------------------------------------------------------

def now_iso() -> str:
    return datetime.now(timezone.utc).isoformat(timespec="seconds")


def task_dir(task_name: str) -> Path:
    return PHASES_DIR / task_name


def task_index_path(task_name: str) -> Path:
    return task_dir(task_name) / "index.json"


def load_task_index(task_name: str) -> dict:
    path = task_index_path(task_name)
    if not path.exists():
        die(f"Task not found: {path}\n→ /harness {task_name} 으로 먼저 phase A~D를 진행하세요.")
    return json.loads(path.read_text(encoding="utf-8"))


def save_task_index(task_name: str, data: dict) -> None:
    task_index_path(task_name).write_text(
        json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )


def die(msg: str, code: int = 1) -> None:
    print(f"[harness] ERROR: {msg}", file=sys.stderr)
    sys.exit(code)


def info(msg: str) -> None:
    print(f"[harness] {msg}")


def run_cmd(args: list[str], check: bool = True, capture: bool = False) -> subprocess.CompletedProcess:
    if capture:
        return subprocess.run(args, check=check, capture_output=True, text=True)
    return subprocess.run(args, check=check, text=True)


# ----------------------------------------------------------------------
# Git
# ----------------------------------------------------------------------

def git(args: list[str], capture: bool = True, check: bool = True) -> str:
    proc = run_cmd(["git", *args], check=check, capture=capture)
    return (proc.stdout or "").strip()


def current_branch() -> str:
    return git(["rev-parse", "--abbrev-ref", "HEAD"])


def ensure_branch(task_name: str) -> str:
    branch = f"{BRANCH_PREFIX}{task_name}"
    if current_branch() == branch:
        return branch
    # 존재하면 checkout, 아니면 생성
    branches = git(["branch", "--list", branch])
    if branches:
        info(f"기존 브랜치 체크아웃: {branch}")
        git(["checkout", branch], capture=False)
    else:
        info(f"신규 브랜치 생성: {branch} (from main)")
        git(["checkout", "-b", branch, "main"], capture=False)
    return branch


def has_changes() -> bool:
    return bool(git(["status", "--porcelain"]))


def staged_files() -> list[str]:
    return [line for line in git(["diff", "--cached", "--name-only"]).splitlines() if line]


def commit_code(step_id: str, summary: str) -> None:
    """Step의 코드 변경을 커밋. 메타데이터 파일은 제외."""
    if not has_changes():
        info(f"코드 변경 없음 — 코드 커밋 건너뜀")
        return
    # 메타데이터 외 모든 변경을 스테이징
    git(["add", "-A", ":!phases"], capture=False)
    if not staged_files():
        info("스테이징된 코드 변경 없음 — 코드 커밋 건너뜀")
        return
    msg = f"feat: [{step_id}] {summary}"
    git(["commit", "-m", msg], capture=False)
    info(f"코드 커밋: {msg}")


def commit_metadata(step_id: str, status: str) -> None:
    git(["add", "phases/"], capture=False)
    if not staged_files():
        return
    msg = f"chore: [{step_id}] {status} 메타데이터 갱신"
    git(["commit", "-m", msg], capture=False)
    info(f"메타데이터 커밋: {msg}")


# ----------------------------------------------------------------------
# Step 실행
# ----------------------------------------------------------------------

def find_next_pending(data: dict) -> dict | None:
    for step in data["steps"]:
        if step["status"] in (STATE_PENDING, STATE_IN_PROGRESS):
            return step
    return None


def get_step(data: dict, step_id: str) -> dict:
    for step in data["steps"]:
        if step["id"] == step_id:
            return step
    die(f"Step not found: {step_id}")


def read_step_md(task_name: str, step_id: str) -> str:
    path = task_dir(task_name) / f"{step_id}.md"
    if not path.exists():
        die(f"Step file not found: {path}")
    return path.read_text(encoding="utf-8")


def build_claude_prompt(task_name: str, step: dict, completed_summaries: list[str]) -> str:
    step_md = read_step_md(task_name, step["id"])
    summary_block = ""
    if completed_summaries:
        summary_block = "\n## 이전 step 완료 요약\n" + "\n".join(f"- {s}" for s in completed_summaries) + "\n"
    return (
        "다음 step을 구현하시오. 작업 완료 후 AC 명령을 실행해 검증하시오.\n"
        "구현은 시그니처 수준 지시를 따르되, 비즈니스 규칙은 docs/ 참조를 통해 정확히 반영하시오.\n"
        f"{summary_block}\n"
        f"## Step 명세\n\n{step_md}\n"
    )


def run_with_claude(prompt: str) -> tuple[bool, str]:
    """`claude -p` (non-interactive) 호출. Claude CLI 미설치 시 False 반환."""
    try:
        proc = subprocess.run(
            ["claude", "-p", prompt, "--allowedTools", "Edit,Write,Bash,Read,Grep,Glob"],
            capture_output=True, text=True, timeout=1800,
        )
        return proc.returncode == 0, proc.stdout
    except FileNotFoundError:
        return False, "claude CLI not found"
    except subprocess.TimeoutExpired:
        return False, "claude CLI timeout (30분)"


def run_ac_commands(commands: list[str]) -> tuple[bool, str]:
    """AC 명령들을 순차 실행. 모두 성공해야 True."""
    outputs = []
    for cmd in commands:
        info(f"  AC 실행: {cmd}")
        try:
            proc = subprocess.run(cmd, shell=True, capture_output=True, text=True, timeout=600, cwd=PROJECT_ROOT)
            outputs.append(f"$ {cmd}\nexit={proc.returncode}\n{proc.stdout[-2000:]}\n{proc.stderr[-2000:]}")
            if proc.returncode != 0:
                return False, "\n".join(outputs)
        except subprocess.TimeoutExpired:
            return False, "\n".join(outputs) + f"\n[timeout] {cmd}"
    return True, "\n".join(outputs)


def execute_step(task_name: str, step: dict, data: dict, args: argparse.Namespace) -> bool:
    info(f"=== Step 실행: {step['id']} — {step['title']} ===")

    # 상태 = in_progress
    step["status"] = STATE_IN_PROGRESS
    step.setdefault("started_at", now_iso())
    save_task_index(task_name, data)

    # 이전 step 요약 수집
    completed_summaries = [
        f"{s['id']}: {s.get('summary', '')}" for s in data["steps"] if s["status"] == STATE_COMPLETED
    ]

    # Claude 호출 (옵션)
    if not args.no_claude:
        prompt = build_claude_prompt(task_name, step, completed_summaries)
        if args.dry_run:
            print("\n--- DRY RUN: Claude 프롬프트 ---")
            print(prompt[:2000] + ("\n...(생략)" if len(prompt) > 2000 else ""))
            print("--- END ---\n")
            return True
        info("Claude CLI 호출 중...")
        ok, out = run_with_claude(prompt)
        if not ok:
            info(f"Claude 호출 실패 또는 미설치 — 수동 실행 모드로 전환합니다.")
            info(f"step{step['id']}.md를 직접 구현 후 다음 명령으로 완료 처리하세요:")
            info(f"  python3 scripts/execute.py {task_name} complete {step['id']} --summary \"...\"")
            return False

    # AC 검증
    ac_commands = step.get("ac_commands", [])
    if ac_commands:
        ok, log = run_ac_commands(ac_commands)
        if not ok:
            info("AC 검증 실패")
            print(log)
            return False
    else:
        info("AC 명령이 정의되지 않음 — 수동 검증 필요")

    # 성공 처리
    step["status"] = STATE_COMPLETED
    step["completed_at"] = now_iso()
    if "summary" not in step or not step["summary"]:
        step["summary"] = step.get("title", "")
    save_task_index(task_name, data)

    # 2단계 커밋
    commit_code(step["id"], step["summary"])
    commit_metadata(step["id"], STATE_COMPLETED)

    info(f"Step 완료: {step['id']}")
    return True


# ----------------------------------------------------------------------
# 명령 핸들러
# ----------------------------------------------------------------------

def cmd_run(args: argparse.Namespace) -> None:
    data = load_task_index(args.task)
    ensure_branch(args.task)

    while True:
        step = find_next_pending(data)
        if step is None:
            info("모든 step 완료 ✓")
            data["completed_at"] = now_iso()
            save_task_index(args.task, data)
            commit_metadata("task", "completed")
            break

        retries = 0
        while retries < MAX_RETRIES:
            ok = execute_step(args.task, step, data, args)
            if ok:
                break
            retries += 1
            step["retry_count"] = retries
            save_task_index(args.task, data)
            if retries < MAX_RETRIES:
                info(f"재시도 ({retries}/{MAX_RETRIES})")
                time.sleep(2)

        if not ok:
            step["status"] = STATE_ERROR
            step["failed_at"] = now_iso()
            save_task_index(args.task, data)
            commit_metadata(step["id"], STATE_ERROR)
            die(f"Step {step['id']} 3회 재시도 모두 실패. 수동 개입 후 retry 명령으로 재개하세요.")

    if args.push:
        branch = current_branch()
        info(f"git push origin {branch}")
        git(["push", "-u", "origin", branch], capture=False)


def cmd_status(args: argparse.Namespace) -> None:
    data = load_task_index(args.task)
    print(f"\nTask: {data['name']} ({data['task_id']})")
    print(f"Branch: {data.get('branch', '?')}")
    print(f"Started: {data.get('started_at') or '-'}")
    print(f"Completed: {data.get('completed_at') or '-'}\n")
    print(f"{'STEP':<10} {'STATUS':<14} {'TITLE':<40} RETRIES")
    print("-" * 80)
    for s in data["steps"]:
        print(f"{s['id']:<10} {s['status']:<14} {s['title'][:40]:<40} {s.get('retry_count', 0)}")


def cmd_next(args: argparse.Namespace) -> None:
    data = load_task_index(args.task)
    step = find_next_pending(data)
    if step is None:
        info("진행 중인 step 없음")
        return
    print(f"\n=== 다음 step: {step['id']} — {step['title']} ===\n")
    print(read_step_md(args.task, step["id"]))


def cmd_retry(args: argparse.Namespace) -> None:
    data = load_task_index(args.task)
    changed = False
    for s in data["steps"]:
        if s["status"] in (STATE_ERROR, STATE_BLOCKED):
            info(f"Reset to pending: {s['id']}")
            s["status"] = STATE_PENDING
            s["retry_count"] = 0
            s["failed_at"] = None
            changed = True
    if changed:
        save_task_index(args.task, data)
        info("이제 'python3 scripts/execute.py <task>' 로 재실행하세요.")
    else:
        info("재시도할 step 없음")


def cmd_reset(args: argparse.Namespace) -> None:
    data = load_task_index(args.task)
    step = get_step(data, args.step_id)
    step["status"] = STATE_PENDING
    step["retry_count"] = 0
    step["started_at"] = None
    step["completed_at"] = None
    step["failed_at"] = None
    step["summary"] = None
    save_task_index(args.task, data)
    info(f"Reset: {args.step_id} → pending")


def cmd_complete(args: argparse.Namespace) -> None:
    data = load_task_index(args.task)
    step = get_step(data, args.step_id)
    step["status"] = STATE_COMPLETED
    step["completed_at"] = now_iso()
    if args.summary:
        step["summary"] = args.summary
    save_task_index(args.task, data)
    commit_metadata(step["id"], STATE_COMPLETED)
    info(f"Manually completed: {args.step_id}")


# ----------------------------------------------------------------------
# Argparse
# ----------------------------------------------------------------------

def parse_args() -> argparse.Namespace:
    p = argparse.ArgumentParser(prog="execute.py", description="Harness step 실행기")
    p.add_argument("task", help="task name (예: course-mvp-backend)")
    sub = p.add_subparsers(dest="command")

    sub.add_parser("status", help="현재 상태 출력")
    sub.add_parser("next", help="다음 pending step 출력")
    sub.add_parser("retry", help="error/blocked step을 pending으로 리셋")

    reset_p = sub.add_parser("reset", help="특정 step을 pending으로 리셋")
    reset_p.add_argument("step_id")

    complete_p = sub.add_parser("complete", help="step을 수동 완료 처리")
    complete_p.add_argument("step_id")
    complete_p.add_argument("--summary", default=None)

    p.add_argument("--push", action="store_true", help="완료 후 git push")
    p.add_argument("--dry-run", action="store_true", help="실제 실행 없이 출력만")
    p.add_argument("--no-claude", action="store_true", help="Claude CLI 호출 생략 (메타데이터만 관리)")

    return p.parse_args()


def main() -> None:
    args = parse_args()
    handlers = {
        None: cmd_run,
        "status": cmd_status,
        "next": cmd_next,
        "retry": cmd_retry,
        "reset": cmd_reset,
        "complete": cmd_complete,
    }
    handler = handlers.get(args.command, cmd_run)
    handler(args)


if __name__ == "__main__":
    main()
