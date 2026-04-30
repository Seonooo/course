# Git 워크플로우

> 본 프로젝트의 브랜치 전략, 커밋 메시지, PR 룰.

---

## 1. 협업 형태

Solo 평가 과제. 다른 개발자와의 동시 작업은 가정하지 않는다.

---

## 2. 브랜치 전략 — GitHub Flow

```
main          ────┬──────┬──────┬───►   (보호 브랜치)
                  │      │      │
                 PR     PR     PR
                  │      │      │
feat/signup    ●──┘      │      │
feat/courses          ●──┘      │
docs/rules                   ●──┘
```

- `main`: 항상 동작 가능한 상태 유지
- 모든 작업은 feature 브랜치 → PR로 main 병합
- main 직접 push 금지

### 브랜치 네이밍

| 접두 | 용도 | 예시 |
|------|------|------|
| `feat/` | 신기능 | `feat/enrollment-api` |
| `fix/` | 버그 수정 | `fix/concurrency-deadlock` |
| `docs/` | 문서 변경 | `docs/api-spec` |
| `refactor/` | 리팩터 (기능 변경 없음) | `refactor/extract-validator` |
| `test/` | 테스트 추가/수정 | `test/concurrency-scenarios` |
| `chore/` | 빌드·설정·dependency | `chore/spotless-config` |

규칙:
- 소문자, 하이픈
- 의미 있는 1~2 단어
- 한국어/공백/특수문자 금지 (URL/CLI 호환)

---

## 3. 커밋 메시지 — Conventional Commits, 한국어

### 형식

```
<type>: <subject>

<body — 선택>

<footer — 선택>
```

### Type

| type | 의미 |
|------|------|
| `feat` | 신기능 |
| `fix` | 버그 수정 |
| `docs` | 문서만 변경 |
| `refactor` | 기능 변경 없는 리팩터 |
| `test` | 테스트 추가/수정 |
| `chore` | 빌드/설정/dependency |
| `style` | 포매팅, 세미콜론 등 (코드 동작 변경 없음) |

### Subject 룰

- 한국어
- 50자 이내
- 마침표 없음
- 명령형 어미("추가", "수정", "변경") 권장

### 예시

```
feat: 회원 가입 API 추가
fix: 정원 카운터 race condition 수정
docs: api-spec에 멱등성 정책 섹션 추가
test: 동시성 시나리오 SC-ENROLL-CONCURRENCY-01 추가
chore: Spotless + Google Java Format 적용
refactor: enrollment service 트랜잭션 경계 분리
```

### 커밋 단위

- 한 커밋 = 한 논리적 변경
- 검토 가능한 크기 (수십 ~ 수백 줄)
- WIP 커밋은 PR 내에서만 보존 (Squash 머지로 정리됨)

### Footer (선택)

관련 이슈/시나리오/PRD 항목 표기.

```
feat: 수강 신청 API 구현

부분 성공/실패 응답 구조와 멱등성 키 처리를 포함.

Refs: SC-ENROLL-01, SC-ENROLL-PARTIAL-01, SC-ENROLL-IDEMPOTENT-01
PRD: §5.3.2
```

---

## 4. PR 룰

### 4.1 PR 제목

커밋 메시지와 동일 형식.

```
feat: 수강 신청 API 구현 (SC-ENROLL-01 ~ SC-ENROLL-PARTIAL-01)
```

### 4.2 PR 본문

`.github/pull_request_template.md` 사용. 다음 항목 포함:

- 변경 요약
- 관련 PRD 항목
- 구현된 시나리오 ID
- 검증 체크리스트

### 4.3 머지 전략 — Squash and Merge

- 한 PR = 한 커밋 → main 커밋 로그가 깨끗
- WIP·fixup 커밋은 PR 내에 보존, main에는 노출 X
- main 커밋 메시지는 PR 제목 + 본문 요약

### 4.4 셀프 머지

Solo이므로 셀프 머지 가능. 단 머지 전 다음 확인:

1. CI 통과 (빌드, 테스트, Spotless)
2. PR 본문 체크리스트 모두 충족
3. 시나리오 ID가 본문에 명시됨

---

## 5. main 보호

GitHub repo 설정으로 다음을 강제하길 권장:

- Push 금지 (PR을 통해서만 머지)
- Force push 금지
- 머지 전 CI 통과 필수 (선택)

---

## 6. 관련 문서

- [코딩 컨벤션](./coding.md)
- [문서화 룰](./documentation.md)
- [리뷰 체크리스트](./review-checklist.md)
