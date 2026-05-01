# 동시성 · 멱등성 전략

> 수강 신청의 정원 정확성과 따닥(중복 클릭) 방어를 위한 설계 결정.
> 데이터 모델 컬럼은 [erd.md](./erd.md), API 명세는 [api-spec.md](./api-spec.md), 시나리오는 [testing.md](./testing.md) 참조.

---

## 1. 다루는 위험 — 3가지

본 시스템에서 동시성/멱등성 관련 위험은 다음 3가지로 분류된다.

| # | 위험 | 시나리오 | 방어 계층 |
|---|------|---------|----------|
| R1 | **정원 초과** | 정원 10명 강의에 동시 100건 요청 → 11명 이상 등록 | 조건부 UPDATE |
| R2 | **따닥 (중복 클릭)** | 사용자가 신청 버튼을 빠르게 두 번 클릭 → 같은 강의 두 번 처리 | 멱등성 키 |
| R3 | **동일 강의 중복 신청** | 클라이언트가 별도 시점에 같은 강의를 두 번 신청 | DB 유니크 제약 |

→ 세 방어막은 **독립적**이다. 한 계층이 우회되어도 다음에서 막힌다.

```mermaid
flowchart LR
    Req[수강 신청 요청] --> M1{R2: 멱등성 키 캐시 적중?}
    M1 -- 적중 --> Cached[저장된 응답 반환]
    M1 -- 미적중 --> M2{R3: user+course 유니크?}
    M2 -- 위반 --> Dup[중복 신청 에러]
    M2 -- 통과 --> M3{R1: count<max 조건부 UPDATE}
    M3 -- 영향 0 --> Full[정원 초과 에러]
    M3 -- 영향 1 --> Insert[Enrollment INSERT]
    Insert --> Save[멱등 응답 저장]
```

---

## 2. R1 — 정원 초과 방어: 락 전략 비교 및 채택

### 2.1 후보 비교

| 후보 | 메커니즘 | 정원 보장 | Throughput | 데드락 위험 | 코드 복잡도 |
|------|---------|----------|-----------|------------|------------|
| A. 비관적 락 (`SELECT ... FOR UPDATE`) | 행 잠금 → SELECT → UPDATE | ✅ | ❌ 락 대기 직렬화 | ⚠️ 다중 행 락 시 발생 | 보통 |
| B. 낙관적 락 (`@Version`) | 충돌 시 재시도 | ✅ (재시도 시) | ⚠️ 폭주 시 재시도 폭증 | 없음 | 보통 |
| **C. 조건부 UPDATE** ✅ | `UPDATE ... WHERE count<max` 단일 쿼리 | ✅ (DB 행 원자성) | ✅ 락 대기 최소 | ✅ 거의 없음 | 단순 |
| D. 분산 락 (Redis 등) | 외부 락 매니저 | ✅ | ⚠️ 네트워크 RTT | 낮음 | 인프라 추가 |

### 2.2 채택안: C — 조건부 UPDATE

```sql
UPDATE courses
SET enrollment_count = enrollment_count + 1
WHERE id = :courseId AND enrollment_count < max_capacity
```

- 영향 행 수가 **0이면 정원 초과**, **1이면 성공**.
- 단일 쿼리이므로 DB의 행 단위 원자성으로 정원 정확성 보장.

**대안 검토**:
- A 비관적 락: 락 대기로 throughput 저하. 다중 강의 신청 시 락 획득 순서로 인한 데드락 위험.
- B 낙관적 락: 인기 강의 폭주 시 재시도 폭증 → "쿠폰 재고 관리와 같이 짧은 시간에 요청이 몰리는 경우 OptimisticLockException이 자주 발생하며 재시도 과정에서 더 많은 충돌이 발생" ([velog @dangddoong](https://velog.io/@dangddoong/learning-solutions-concurrency-issues-e-commerce-inventory-management-logic)).
- D 분산 락: 단일 H2 노드 MVP에 인프라 과잉.

**사유**:
- 단일 쿼리로 락 획득 비용이 사실상 0 — *"매우 엄격한 비관적 락은 성능이 극도로 낮고 고동시성에서 데드락이 쉽게 발생한다"* ([Keep It Simple](https://www.dingyuqi.com/en/article/designing-inventory-deduction-systems-under-high-concurrency/)).
- 단일 행 단일 쿼리는 데드락 발생 경로 자체가 없음.
- "신청자 수 카운터 증가"라는 우리 케이스의 단순성과 정확히 부합.
- *"원자적 SQL 증감 연산은 운영 복잡도를 줄이면서 재고 관리 시스템 성능을 개선한다"* ([Harry's Engineering](https://medium.com/harrys-engineering/atomic-increment-decrement-operations-in-sql-and-fun-with-locks-f7b124d37873)).

### 2.3 자주 묻는 오해

> "조건부 UPDATE는 race condition 위험이 있다"

**오해입니다.** Race condition은 `SELECT → 검증 → UPDATE` 패턴에서 발생합니다. `UPDATE ... WHERE count<max` 단일 쿼리는 DB 엔진의 행 단위 원자성으로 정확성이 보장됩니다.

---

## 3. R2 — 따닥 방어: 멱등성 정책

### 3.1 정책 요약

| 항목 | 값 | 근거 |
|------|---|------|
| 헤더 | `Idempotency-Key` | 토스페이먼츠 표준 차용 |
| 키 형식 | UUID v4 권장, 1~300자 | 토스페이먼츠 |
| 식별 조합 | `(user_id, key, request_url, http_method)` | 토스페이먼츠 |
| TTL | **1일 (24시간)** | 따닥/재시도 윈도우로 충분, 저장소 부담 최소화 |
| 적용 대상 | `POST /api/enrollments` (필수 아님, 헤더 있을 때 보장) | MVP 범위 |
| 처리 중 타임아웃 | **30초** | 카카오페이 락 TTL 3초의 확장 |

### 3.2 처리 흐름 — "이력 기반 멱등성"

카카오페이 사례를 차용한다 ([카카오페이 기술 블로그](https://tech.kakaopay.com/post/troubleshooting-logs-as-a-junior-developer/)):

> *"먼저 동일 요청의 처리 이력 존재 여부 확인 → 이력이 있으면 해당 이력을 바탕으로 응답을 반환 → 이력이 없으면 처리 후 결과 기록"*

```mermaid
sequenceDiagram
    participant C as 클라이언트
    participant S as 신청 Service
    participant IK as Idempotency 저장소
    participant DB as Course/Enrollment

    C->>S: POST /enrollments<br/>Idempotency-Key: abc-123
    S->>IK: 키 조회

    alt 이력 없음
        S->>IK: IN_PROGRESS 기록 (별도 트랜잭션)
        S->>DB: 조건부 UPDATE + INSERT (본 트랜잭션)
        S->>IK: COMPLETED + 응답 저장
        S-->>C: 응답
    else 이력 == COMPLETED
        S-->>C: 저장된 응답 그대로 반환
    else 이력 == IN_PROGRESS (30초 이내)
        S-->>C: 409 IDEMPOTENT_REQUEST_PROCESSING
    else 이력 == IN_PROGRESS (30초 초과, stale)
        S->>IK: stale 정리 후 재처리
    else 키 동일 + 본문 다름
        S-->>C: 422 IDEMPOTENT_REQUEST_MISMATCH
    end
```

### 3.3 충돌 처리 규칙

| 상황 | HTTP | 에러 코드 |
|------|------|----------|
| 키 형식 오류 (300자 초과 등) | 400 | `INVALID_IDEMPOTENCY_KEY` |
| 동일 키, 동일 본문, 처리 완료 | 200 | (저장된 응답 반환) |
| 동일 키, 동일 본문, 처리 중 (30초 이내) | 409 | `IDEMPOTENT_REQUEST_PROCESSING` |
| 동일 키, **다른 본문** | 422 | `IDEMPOTENT_REQUEST_MISMATCH` |

> 본문 비교는 **SHA-256 해시**로 저장·비교한다 (전체 본문 저장 방지).
>
> **비교 방식: byte-equal** — 직렬화된 본문의 바이트 시퀀스가 정확히 같아야 동일 본문으로 인식한다. 의미적으로 같지만 순서·공백이 다른 본문(예: `[100, 101]` vs `[101, 100]`)은 **다른 본문**으로 처리되어 422 `IDEMPOTENT_REQUEST_MISMATCH`로 응답한다.
>
> **사유**: Stripe / Toss / AWS 등 표준 멱등키 구현이 byte-equal. 정규화 후 비교는 룰 폭발(필드 추가 시마다 정규화 룰 갱신) 위험. 클라이언트 책임 모델("같은 키로 재시도하려면 정확히 같은 본문을 보내라")이 더 명확.

### 3.4 처리 중 타임아웃 — 30초

**사유**: 서버 크래시·재배포 등으로 IN_PROGRESS 상태가 영구히 남아 동일 키의 후속 요청을 영원히 막는 사고를 방지.

- 카카오페이는 Redis 분산 락 TTL을 3초로 두었으나, 우리는 락이 아닌 **상태 기록**이므로 더 길게 잡아야 한다 (정상 처리 완료 시간 + 여유).
- 30초는 일반적인 트랜잭션 타임아웃의 상한 + 안전 마진.

### 3.5 저장·정리 전략

응답 본문 저장과 만료 레코드 정리에 대한 운영 정책.

#### 응답 본문 크기 상한

- `response_body` 컬럼은 **16KB 상한** (`VARCHAR(16384)`).
- 응답이 16KB를 초과하는 요청은 **멱등성 캐시를 적용하지 않고** 매번 재처리한다.
  - 50개 강의 모두 SUCCESS인 정상 응답은 약 6~8KB. 16KB는 약 2배 여유로, **정상 동작은 항상 캐시 적용**되며 미적용은 비정상적 응답에 한정.
  - 다중 강의 신청 응답이 비정상적으로 커지는 경우에도 저장소가 폭증하지 않도록 한다.

**캐시 미적용 시 정합성**: R3(DB 유니크 제약 `(user_id, course_id)`)이 그대로 동작. 동일 키 재요청 시 강의별 결과는 모두 `DUPLICATE_ENROLLMENT`로 응답되어 over-booking 위험 없음. 시나리오 [`SC-ENROLL-IDEMPOTENT-LARGE-01`](./testing.md) 참조.

**대안**: 8KB 유지 / TEXT 무제한 / 응답 재구성 / 압축 저장.

**사유**:
- 8KB는 50개 응답에 빠듯해 정상 경로에서도 캐시 미적용이 빈발 → 따닥(R2) 방어 약화 → 기각.
- TEXT 무제한은 운영에서 행 크기 폭증 위험 (다중 신청 응답이 가변).
- 응답 재구성은 비즈니스 로직 재실행을 유발해 멱등성 본질을 깬다.
- 압축은 MVP에 불필요한 복잡도. 16KB 상한이 가장 단순하면서 안전.

#### 만료 레코드 정리

**채택안**: lazy 검증 + 주기적 배치의 이중 전략.

| 계층 | 동작 | 시점 |
|------|------|------|
| Lazy 검증 | 조회 시 `created_at < NOW() - INTERVAL 1 DAY`이면 만료 처리 | 매 요청 |
| 배치 정리 | `DELETE FROM idempotency_keys WHERE created_at < NOW() - INTERVAL 1 DAY` | Spring `@Scheduled` 일 1회 |

- Lazy 검증만 두면 만료 레코드가 누적되어 인덱스가 비대화된다.
- 배치만 두면 배치 실행 전 시점에 만료 응답이 잘못 반환될 수 있다.
- 두 계층을 함께 두면 어느 쪽이 실패해도 정합성이 유지된다.

> `created_at` 컬럼에 인덱스가 필요하다 — 정리 쿼리의 풀 스캔 방지. [erd.md](./erd.md) 참조.

---

## 4. R3 — 중복 신청 방어: DB 유니크 제약

- `enrollments` 테이블에 `(user_id, course_id)` **복합 유니크 제약**.
- 멱등성 키와 무관하게 **다른 요청·다른 시점에서의 중복**도 막는 안전망.
- 위반 시 `DataIntegrityViolationException` → `409 DUPLICATE_ENROLLMENT`.

> 컬럼/인덱스 정의는 [erd.md](./erd.md) 참조.

---

## 5. 트랜잭션 경계

### 5.1 결정: 멱등성 키와 본 비즈니스 로직 분리

**채택안**: 멱등성 키 INSERT/UPDATE는 **본 신청 트랜잭션과 분리된 별도 트랜잭션**.

```
[T1] 멱등키 IN_PROGRESS 기록 (REQUIRES_NEW)  ← 즉시 커밋
[T2] 본 신청 처리 (조건부 UPDATE + Enrollment INSERT)
[T3] 멱등키 COMPLETED + 응답 저장 (REQUIRES_NEW)  ← 즉시 커밋
```

**대안**: 같은 트랜잭션에서 모두 처리.

**사유**:
- 같은 트랜잭션이면 동시 따닥 요청이 **첫 요청의 트랜잭션 격리로 인해 IN_PROGRESS 기록을 보지 못함** → 따닥 방어 실패.
- T1을 별도 트랜잭션으로 즉시 커밋해야 두 번째 요청이 IN_PROGRESS를 즉시 인식하고 409로 응답 가능.
- 카카오페이 가이드: *"외부 호출은 별도 트랜잭션에서 처리하여 내부 로직 영향 최소화"* ([카카오페이 기술 블로그](https://tech.kakaopay.com/post/troubleshooting-logs-as-a-junior-developer/)).

### 5.2 다중 강의 신청 — 강의별 독립 트랜잭션

**채택안**: 다중 신청 시 **강의 1건당 독립 트랜잭션**으로 처리. 일부 실패가 다른 성공에 영향을 주지 않는다.

**사유**: PRD §5.3.2 "일부는 성공하고 일부는 실패할 수 있다 → 부분 성공/실패 응답" 직접 부합.

**구현 흐름**:
```
for each courseId in request:
    try:
        @Transactional 신청 처리 (조건부 UPDATE + INSERT)
        결과 = SUCCESS
    catch (CourseFull | DuplicateEnrollment):
        결과 = FAILED
    각 결과를 응답 배열에 누적
최종 응답 → 멱등키 저장소에 캐시
```

---

## 6. 카운터 정합성 검증

PRD §6.2 "강의 신청자 수와 실제 신청 레코드 수의 일치" 요구사항.

- **정합성 침범 가능 지점**: `Course.enrollment_count`는 비정규화 카운터. 신청 INSERT가 실패하면서 카운터만 증가하는 사고 방지 필요.
- **방어**: 조건부 UPDATE와 Enrollment INSERT는 **같은 트랜잭션**에서 수행. INSERT 실패 시 카운터 증가도 함께 롤백.
- **운영 검증**: 정합성 정합성 검증 쿼리 (검토 도구):
  ```sql
  SELECT c.id, c.enrollment_count, COUNT(e.id) 
  FROM courses c LEFT JOIN enrollments e ON c.id = e.course_id
  GROUP BY c.id 
  HAVING c.enrollment_count <> COUNT(e.id)
  ```

---

## 7. 동시성 검증 시나리오

본 전략의 정확성은 [testing.md](./testing.md)의 다음 시나리오로 검증한다.

| 시나리오 ID | 검증 내용 |
|------------|---------|
| `SC-ENROLL-CONCURRENCY-01` | 정원 10명, 동시 100건 → 정확히 10건 성공 |
| `SC-ENROLL-CONCURRENCY-02` | 동일 회원 동시 다중 요청 → 1건만 성공 |
| `SC-ENROLL-IDEMPOTENT-01` | 동일 멱등키 재요청 → 첫 응답 그대로 반환 |
| `SC-ENROLL-IDEMPOTENT-02` | 동일 키 + 다른 본문 → 422 |
| `SC-ENROLL-IDEMPOTENT-03` | IN_PROGRESS 재요청 → 409 |
| `SC-ENROLL-PARTIAL-01` | 다중 신청 부분 성공/실패 응답 |

---

## 8. 향후 확장 — 분산 환경

> 본 전략은 단일 H2 노드 MVP 기준. 분산 환경으로 확장 시 변경 지점.

### 8.1 다중 WAS 환경

- 조건부 UPDATE는 DB 단일 행 원자성에 의존하므로 **WAS 다중화에는 영향 없음**. 그대로 유지 가능.
- 멱등성 저장소도 DB 기반이므로 영향 없음.

### 8.2 DB 샤딩 / 캐시 도입

- `Course`를 캐시(Redis 등)로 옮기면 단일 행 원자성이 깨짐 → 분산 락 또는 이벤트 기반 카운터로 전환 검토.
- 우아한형제들 사례 참조: *"Redis 단일 스레드를 이용해 동시성 이슈 해결, RDB는 영속성, Redis는 실시간 카운터"* ([우아한형제들 기술블로그](https://techblog.woowahan.com/2709/)).

### 8.3 글로벌 락 필요 시

- MySQL의 user-level lock(`GET_LOCK`)을 분산 락 매니저로 활용 가능 ([우아한형제들 — MySQL 분산락](https://techblog.woowahan.com/2631/)).
- Redisson 기반 RLock도 일반적 선택지.

---

## 9. 출처

- [멱등성이 뭔가요? | 토스페이먼츠 개발자센터](https://docs.tosspayments.com/blog/what-is-idempotency)
- [멱등키 | 토스페이먼츠 개발자센터](https://docs.tosspayments.com/guides/using-api/idempotency-key)
- [주니어 서버 개발자가 유저향 서비스를 개발하며 마주쳤던 이슈와 해결 방안 | 카카오페이 기술 블로그](https://tech.kakaopay.com/post/troubleshooting-logs-as-a-junior-developer/)
- [선물하기 시스템의 상품 재고는 어떻게 관리되어질까? | 우아한형제들 기술블로그](https://techblog.woowahan.com/2709/)
- [MySQL을 이용한 분산락으로 여러 서버에 걸친 동시성 관리 | 우아한형제들 기술블로그](https://techblog.woowahan.com/2631/)
- [How to reduce inventory under high concurrency? | Keep It Simple](https://www.dingyuqi.com/en/article/designing-inventory-deduction-systems-under-high-concurrency/)
- [Atomic Increment/Decrement operations in SQL and fun with locks | Harry's Engineering](https://medium.com/harrys-engineering/atomic-increment-decrement-operations-in-sql-and-fun-with-locks-f7b124d37873)
- [쇼핑몰 재고관리 - 동시성 문제 해결방법 탐구 | velog @dangddoong](https://velog.io/@dangddoong/learning-solutions-concurrency-issues-e-commerce-inventory-management-logic)
