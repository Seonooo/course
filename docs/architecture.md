# 시스템 아키텍처

> 강의 플랫폼 백엔드의 전체 구조와 설계 결정.
> 동시성·멱등성 전략은 [concurrency.md](./concurrency.md)에, 데이터 모델은 [erd.md](./erd.md)에, API 명세는 [api-spec.md](./api-spec.md)에서 다룬다.

---

## 1. 시스템 컨텍스트

```mermaid
flowchart LR
    Client[클라이언트<br/>웹 / 모바일]
    WAS[Spring Boot WAS]
    DB[(H2 / RDBMS)]

    Client -- HTTP/JSON --> WAS
    WAS -- JPA --> DB
```

- **단일 노드 구성**을 전제로 한다. MVP 범위에서는 분산 환경(다중 WAS, 분산 락 인프라)을 도입하지 않는다.
- 분산 환경 대응은 향후 확장 시 [concurrency.md §향후 확장](./concurrency.md)에서 다룬다.

---

## 2. 기술 스택

| 영역 | 채택 | 사유 |
|------|------|------|
| 언어 | Java 21 | LTS, Record/Pattern Matching 등 표현력 |
| 프레임워크 | Spring Boot 3.x | PRD 명시 |
| ORM | Spring Data JPA | PRD 명시 |
| DB | H2 (In-memory) | PRD 권장. 단일 노드 MVP에 적합 |
| 빌드 | Gradle (Kotlin DSL) | 표준 |
| 테스트 | JUnit 5 + AssertJ + Spring Boot Test | 표준 조합 |

---

## 3. 패키지 구조 — 도메인 단위 분리

**채택안**: 도메인(`user` / `course` / `enrollment`)별 패키지 + 각 도메인 내 레이어 분리.

```
com.example.course
├── user
│   ├── controller
│   ├── service
│   ├── domain          # Entity, 값 객체, 도메인 서비스
│   └── repository
├── course
│   └── ...
├── enrollment
│   └── ...
├── common              # 공통 횡단 관심사
│   ├── auth            # 인증 (X-User-Id 추출)
│   ├── exception       # 글로벌 예외 핸들러
│   ├── idempotency     # 멱등성 처리
│   └── config
└── CourseApplication.java
```

**대안**:
- 레이어 우선 분리 (`controller/`, `service/`, `repository/`를 최상위) → 도메인 경계 흐려짐, 단일 책임 분리 어려움.
- 헥사고날 아키텍처 → MVP 규모에 비해 추상화 비용 과다.

**사유**:
- PRD §6.3 "도메인 단위로 책임이 분리된 계층 구조" 직접 부합.
- 새 도메인(예: 결제, 후기) 추가 시 변경 영향이 패키지 하나로 국소화.
- `common`은 도메인이 아닌 공통 인프라성 코드만 담는다 (도메인 로직 유출 금지).

---

## 4. 레이어 구조

```mermaid
flowchart TB
    Controller[Controller<br/>HTTP 입출력 / 검증]
    Service[Service<br/>유스케이스 / 트랜잭션 경계]
    Domain[Domain<br/>비즈니스 규칙 / 엔티티]
    Repository[Repository<br/>영속성]

    Controller --> Service
    Service --> Domain
    Service --> Repository
    Repository --> Domain
```

### 각 레이어 책임

| 레이어 | 책임 | 금지 |
|-------|-----|------|
| Controller | 요청 검증, DTO ↔ 도메인 변환, 응답 형식 | 비즈니스 로직 |
| Service | 유스케이스 조립, 트랜잭션 경계 | HTTP 의존, 도메인 규칙 직접 구현 |
| Domain | 비즈니스 규칙(정원 검증, 비밀번호 정책 등), 엔티티 | Spring/JPA 외 인프라 의존 |
| Repository | DB 접근, 쿼리 | 비즈니스 로직 |

### 트랜잭션 경계

- **트랜잭션은 Service 레이어에서 시작·종료**한다 (`@Transactional`).
- Controller에서 `@Transactional`을 선언하지 않는다 (HTTP 응답 시점에 트랜잭션이 살아있는 부작용 방지).
- 멱등성 키 기록과 본 비즈니스 로직은 **분리 트랜잭션**으로 처리한다. 상세는 [concurrency.md](./concurrency.md) 참조.

---

## 5. 인증 / 권한 — MVP 간이 인증

**채택안**: `X-User-Id` 헤더 기반 간이 인증.

- 클라이언트는 인증된 사용자 ID를 `X-User-Id` 헤더로 전달한다.
- `HandlerInterceptor` 또는 `ArgumentResolver`로 헤더를 추출해 컨트롤러에 주입한다.
- 헤더 누락 시 401, 회원이 존재하지 않으면 401, 권한 부족(예: 수강생이 강의 등록) 시 403.

**대안**:
- JWT 발급/검증 — PRD §11에서 out of scope로 명시됨.
- Spring Session — 분산 환경 미고려, 상태 서버.

**사유**:
- PRD가 인증을 명시적 out of scope로 두었으므로 최소 시간으로 권한 분리만 충족.
- 향후 JWT/OAuth로 대체 시 `common.auth` 패키지의 인증 컴포넌트만 교체하면 된다 (의존 역전).

> ⚠️ **운영 환경 사용 금지**: 본 방식은 평가/MVP 한정. 운영에서는 반드시 인증 토큰으로 대체해야 한다.

---

## 6. 횡단 관심사

### 6.1 예외 처리

- `@RestControllerAdvice` 기반 글로벌 예외 핸들러로 통일.
- 도메인 예외(`DomainException`)와 검증 예외(`MethodArgumentNotValidException`)를 분리 매핑.
- 응답 포맷은 [api-spec.md §공통 응답](./api-spec.md)의 단일 형식을 사용한다.

### 6.2 입력 검증

- Bean Validation (`@Valid`, `@NotNull`, `@Email` 등)을 Controller DTO에 적용.
- 비즈니스 규칙 검증(예: 비밀번호 정책)은 도메인 객체 생성 시점에 수행 — Bean Validation으로 표현하기 어려운 규칙은 도메인에서 명시적 검증.

### 6.3 멱등성

- 공통 컴포넌트 `common.idempotency`에서 `Idempotency-Key` 헤더 처리.
- 적용 대상 API는 [api-spec.md 공통 정책](./api-spec.md)에서 명시.
- 정책 상세는 [concurrency.md](./concurrency.md)에서 정의.

### 6.4 로깅

- 요청 단위 traceId(MDC)로 로그 그룹화.
- 동시성/멱등성 관련 분기는 INFO 레벨로 명시적 기록 (디버깅·평가 가시성).

---

## 7. 동시성 전략 — 요약

> 상세 비교 및 채택 근거는 [concurrency.md](./concurrency.md)에서 다룬다.
> 본 섹션은 아키텍처 관점의 위치만 명시한다.

- **수강 신청 정원 보장**: Service 레이어에서 락 전략 적용 (낙관적 / 비관적 / 조건부 UPDATE 중 선택).
- **따닥(중복 클릭) 방어**: `Idempotency-Key` 기반 이력 캐싱.
- **동일 강의 중복 신청 방지**: `(user_id, course_id)` DB 유니크 제약을 안전망으로 사용.

이 세 가지는 **독립된 방어막**으로 작동한다 — 한 계층이 뚫려도 다음 계층에서 막힌다.

---

## 8. 확장성 고려

### 8.1 새로운 회원 유형 추가

- `UserType`을 enum으로 정의하고, 권한 검증을 enum 기반 정책 객체에 위임.
- 새 유형 추가 시 enum + 정책 매핑만 변경.

### 8.2 새로운 정렬 옵션 추가

**채택안**: `CourseSort` enum + Strategy 패턴.

- 컨트롤러는 `?sort=recent|popular|rate` 문자열을 enum으로 매핑.
- 각 enum 값이 자체 정렬 표현(`Sort` 객체 또는 JPQL fragment)을 갖는다.
- 새 정렬 옵션은 enum 추가 + 표현 정의로 끝난다.

**사유**: PRD §6.3 "새로운 정렬 옵션 추가에 유연한 설계" 직접 부합.

### 8.3 새로운 API 추가

- 도메인 패키지 내 Controller/Service만 추가하면 횡단 관심사(예외, 인증, 멱등성)는 자동 적용.

---

## 9. 비용 / 성능

### 9.1 강의 목록 조회 정렬 비용

- "신청자 많은 순", "신청률 높은 순" 정렬은 **매번 COUNT 시 비용 큼**.
- 채택안: `Course.enrollment_count` 비정규화 컬럼 + 인덱스로 O(log N) 정렬.
- 신청 시 카운터 갱신 트랜잭션은 본 신청과 같은 트랜잭션에서 원자적 증가.
- 상세: [concurrency.md](./concurrency.md), [erd.md](./erd.md).

### 9.2 페이지네이션

**채택안**: 오프셋 기반 페이지네이션 (`page`, `size`).

- MVP 데이터 규모에서는 오프셋 비용이 문제되지 않음.
- 커서 기반은 정렬 키 안정성 확보 비용이 크고, "신청자 많은 순"처럼 변동 정렬에서는 일관성 보장이 어려움.

**대안**: 커서 기반 페이지네이션 — 대규모/시간순 정렬에 유리하나 본 케이스에 과함.

---

## 10. 관련 문서

- [rules/documentation.md](./rules/documentation.md) — 문서화 룰
- [rules/coding.md](./rules/coding.md) — 코딩 컨벤션
- [rules/git-workflow.md](./rules/git-workflow.md) — Git 워크플로우
- [rules/review-checklist.md](./rules/review-checklist.md) — 리뷰 체크리스트
- [concurrency.md](./concurrency.md) — 동시성·멱등성 전략 상세
- [erd.md](./erd.md) — 데이터 모델
- [api-spec.md](./api-spec.md) — API 명세
- [testing.md](./testing.md) — 테스트 전략 및 시나리오
- [run.md](./run.md) — 실행 절차
