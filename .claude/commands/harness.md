# /harness — 구조화된 구현 워크플로우

본 프로젝트의 구현 단계를 5단계 워크플로우로 분해하여 자기완결적 step 단위로 실행한다.

## 사용법

```
/harness <task-name>
```

예: `/harness course-mvp-backend`

## 5단계 워크플로우

`/harness <task-name>` 명령을 받으면 다음 단계를 순차 진행한다.

### A. 탐색
- `docs/` 전체를 읽어 현재 결정·정책·시나리오를 파악한다.
- 관련 PRD 항목, 시나리오 ID, 동시성/멱등성 정책, 에러 코드를 정리한다.
- `phases/{task-name}/` 폴더가 이미 존재하면 현재 진행 상황을 보고한다.

### B. 논의
- 구현 전 결정이 필요한 항목을 식별한다.
- 트레이드오프가 있는 결정은 옵션 표 + 추천안 + 사유로 사용자에게 제시한다.
- 사용자의 명시적 합의 이후에만 다음 단계로 진입한다.
- (CLAUDE.md §1 의사결정 프로토콜 준수)

### C. Step 설계
- 자기완결적 작업 단위(step)로 작업을 분해한다.
- **Scope 최소화**: 한 step = 한 도메인/레이어
- **자기완결성**: 외부 컨텍스트 의존 최소화 (단, `docs/`는 자유 참조 허용)
- 분해안을 사용자에게 제시하고 피드백을 받는다.

### D. 파일 생성
- `phases/{task-name}/index.json` — step 메타데이터 (상태, 타임스탬프, 재시도 카운트, 요약)
- `phases/{task-name}/step{N}.md` — 각 step 명세
- 사용자 승인 후에만 생성한다.

### E. 실행
사용자가 다음 명령으로 실행한다.

```bash
python3 scripts/execute.py <task-name> [--push]
```

`execute.py`가 자동으로 처리하는 것:
- 브랜치 관리: `feat/{task-name}` 자동 생성
- 순차 실행: pending step부터 차례로 처리
- 자동 재시도: 실패 시 최대 3회
- 타임스탬프 기록: started_at, completed_at, failed_at
- summary 누적: 완료된 step 요약을 다음 step 프롬프트에 전달
- 2단계 커밋: 코드 변경과 메타데이터 업데이트 분리

## Step 명세 형식

각 `step{N}.md`는 다음 4-요소 구조를 따른다.

```markdown
# Step N — 한 줄 제목

## 의존 컨텍스트 (먼저 읽기)
- docs/<file>.md §<section>
- ...

## 작업
- 시그니처 수준 지시 (함수 인터페이스만)
- 비즈니스 규칙은 docs/ 참조로 단일 출처 유지

## AC (실행 가능)
- 시나리오 ID 통과 (testing.md 참조)
- ./gradlew 명령으로 검증

## 검증 절차
1. 빌드/테스트 명령
2. 필요 시 수동 cURL
```

## 설계 원칙

1. **Scope 최소화** — 한 step = 한 레이어/도메인 변경
2. **자기완결성** — step{N}.md만으로 작업 가능, 단 `docs/`는 자유 참조
3. **시그니처 수준 지시** — 함수 인터페이스·AC만 제시. 구현은 Claude 자율
4. **실행 가능한 AC** — `./gradlew build` 같은 구체적 커맨드. "동작해야 한다" 같은 추상 표현 금지
5. **단일 출처 원칙** — 정책·스키마는 docs/ 참조, step에 복제 금지

## 상태 관리

| 상태 | 의미 |
|------|------|
| `pending` | 미실행 |
| `in_progress` | 실행 중 |
| `completed` | 완료 + summary 기록 |
| `error` | 3회 재시도 후 실패 — 사용자 개입 필요 |
| `blocked` | 외부 개입 필요 (API 키, 수동 설정 등) |

## 관련 문서

- [`scripts/execute.py`](../../scripts/execute.py) — 실행 스크립트
- [`docs/rules/git-workflow.md`](../../docs/rules/git-workflow.md) — 브랜치·커밋 규칙
- [`docs/rules/review-checklist.md`](../../docs/rules/review-checklist.md) — 머지 전 체크리스트
- [`CLAUDE.md`](../../CLAUDE.md) — 의사결정 프로토콜
