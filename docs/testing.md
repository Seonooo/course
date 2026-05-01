# 테스트 전략 및 시나리오

> 강의 플랫폼 백엔드의 테스트 계층, Gherkin 시나리오 카탈로그, 시나리오↔테스트 매핑.
> 시나리오는 [api-spec.md](./api-spec.md)의 케이스 표에서 ID로 참조되며, 동시성/멱등성 정책은 [concurrency.md](./concurrency.md)에서 정의된다.

---

## 1. 개요

본 문서는 다음 3가지를 단일 출처로 관리한다.

1. **테스트 전략** — 어떤 레이어를 어떻게 검증하는가
2. **시나리오 카탈로그** — Gherkin Feature/Scenario로 정리된 행위 명세
3. **시나리오 ↔ 테스트 매핑** — 각 시나리오가 어느 테스트 클래스/메서드에 대응되는가

PRD §10의 평가 기준 중 **"예외 상황이 충분히 고려되었는가"**, **"테스트 코드가 작성되어 있는가"** 두 항목은 본 문서의 시나리오 카탈로그와 매핑 표로 직접 답한다.

---

## 2. 테스트 피라미드

```mermaid
flowchart TB
    subgraph Pyramid[테스트 피라미드]
        E2E[E2E / 동시성 통합<br/>소수, 느림, 핵심 시나리오만]
        Integration[통합 (@SpringBootTest)<br/>주요 유스케이스 흐름]
        Slice[슬라이스 (@WebMvcTest, @DataJpaTest)<br/>레이어 단위 검증]
        Unit[단위 테스트<br/>도메인 로직 / 검증 규칙]
    end
    Unit --> Slice --> Integration --> E2E
```

### 2.1 비중과 역할

| 레이어 | 비중 (목표) | 속도 | 검증 대상 |
|-------|------------|------|----------|
| 단위 | 60% | ms 단위 | 도메인 규칙, 값 객체, 정책 |
| 슬라이스 | 25% | 수십~수백 ms | Controller 입출력, Repository 쿼리 |
| 통합 | 10% | 1~5초 | 유스케이스 전체 흐름 |
| E2E / 동시성 | 5% | 수 초 | 정원 정확성, 멱등성, 부분 성공 |

> 비중은 **테스트 개수 기준**이며 **실행 시간 기준이 아니다**. 빠른 단위 테스트가 다수, 무거운 동시성 테스트는 소수.

---

## 3. 레이어별 테스트 책임

### 3.1 단위 테스트

**대상**: Spring 컨테이너 의존이 없는 순수 도메인 로직.

| 검증 대상 | 예시 |
|----------|------|
| 비밀번호 정책 | "abc123은 통과 / abcdef는 실패 (영소만 1종)" |
| 정원 검증 | `Course.canEnroll(currentCount)` |
| 신청률 계산 | `Course.enrollmentRate()` |
| 회원 유형별 권한 | `UserType.canCreateCourse()` |
| 멱등성 키 형식 | 길이/문자 검증 |

**도구**: JUnit 5 + AssertJ + Parameterized Test (입력 다수 케이스).

**원칙**:
- 외부 의존(DB, HTTP) 없음.
- Mockito 사용 최소화 — 도메인 객체는 직접 생성해서 검증.
- 한 메서드에 하나의 검증 대상.

### 3.2 슬라이스 테스트

#### 3.2.1 Controller 슬라이스 (`@WebMvcTest`)

| 검증 대상 | 예시 |
|----------|------|
| 요청 검증 | `@Valid` 위반 시 400 |
| 응답 형식 | 성공 응답 JSON 구조, 에러 응답 `{code, message, details}` |
| 인증 헤더 처리 | `X-User-Id` 누락 시 401 |
| 권한 검증 | 수강생의 강의 등록 시 403 |
| 에러 매핑 | 도메인 예외 → HTTP 코드 변환 |

**도구**: `@WebMvcTest` + `MockMvc` + `@MockBean` (Service 모킹).

#### 3.2.2 Repository 슬라이스 (`@DataJpaTest`)

| 검증 대상 | 예시 |
|----------|------|
| 정렬 쿼리 | 3가지 정렬 옵션이 올바른 ORDER BY를 생성하는가 |
| 페이지네이션 | offset/limit 동작, totalElements 계산 |
| 조건부 UPDATE | `UPDATE ... WHERE count<max` 영향 행 수 검증 |
| 유니크 제약 | `(user_id, course_id)` 위반 시 `DataIntegrityViolation` |
| 멱등키 식별 조합 | `(user_id, key, url, method)` 유니크 동작 |

**도구**: `@DataJpaTest` + H2 인메모리. `@Sql`로 초기 데이터 주입.

### 3.3 통합 테스트 (`@SpringBootTest`)

**대상**: HTTP → Controller → Service → Repository → DB 전체 흐름.

| 유스케이스 | 검증 |
|----------|------|
| 회원 가입 → 강의 등록 → 수강 신청 | 권한·검증·정원이 일관되게 동작 |
| 정원 초과 신청 | 트랜잭션 롤백, 카운터 변동 없음 |
| 다중 강의 부분 성공 | `results[]` 배열 형식, summary 정확성 |
| 멱등성 키 재요청 | 두 번째 요청에 저장된 응답 그대로 반환 + DB 변경 없음 |

**도구**: `@SpringBootTest(webEnvironment=RANDOM_PORT)` + `TestRestTemplate` 또는 `MockMvc`.

**전략**:
- 각 테스트는 트랜잭션 롤백으로 격리하지 않는다 (실제 커밋 발생을 검증해야 함).
- `@DirtiesContext` 대신 명시적 `@AfterEach` cleanup 또는 `@Transactional` 데이터 검증 후 `@Rollback`.
- 멱등성·동시성처럼 별도 트랜잭션이 필요한 케이스는 `@Transactional` 사용 금지.

### 3.4 동시성 테스트

**대상**: 정원 정확성, 따닥 방어, 멱등성 보장.

#### 검증 시나리오

| 시나리오 | 검증 내용 |
|---------|----------|
| 정원 N에 동시 100건 | 정확히 N건 SUCCESS, 나머지 `COURSE_FULL` |
| 동일 회원 동시 2건 | 1건만 SUCCESS, 1건 `DUPLICATE_ENROLLMENT` |
| 동일 멱등키 동시 2건 | 1건 처리 + 1건 `IDEMPOTENT_REQUEST_PROCESSING` 또는 둘 다 동일 응답 |

#### 권장 헬퍼 — `ConcurrencyTestSupport`

`src/test/java/com/example/course/support/ConcurrencyTestSupport.java`에 정의된 헬퍼를 사용한다.
헬퍼는 다음 룰을 따라 작성되었으며, 새 동시성 테스트도 동일 룰을 준수해야 한다.

```java
ConcurrencyTestSupport.runConcurrently(100, idx -> {
    // idx번째 스레드의 작업 — 예: enroll API 호출
});
// 헬퍼 반환 후 검증: enrollment_count == 정원, 성공 응답 수 == 정원
```

#### 동시성 테스트 작성 룰 (필수)

**1. Pool size = threadCount (cap 금지)**

```java
// ❌ 잘못: 32로 cap → CyclicBarrier가 100개 도달 못 기다리고 BrokenBarrierException
ExecutorService executor = Executors.newFixedThreadPool(Math.min(threadCount, 32));

// ✅ 올바름: 모든 스레드가 실제로 동시 진행되어야 race 재현
ExecutorService executor = Executors.newFixedThreadPool(threadCount);
```

→ 동시성 테스트는 운영 부하가 아니라 **race window 재현**이 목적. cap하면 큐잉되어 race가 사라진다.

**2. 출발 동기화는 CyclicBarrier 1개 권장**

CountDownLatch 3개(ready / start / done)보다 의도가 명확하고 코드가 짧다.

```java
CyclicBarrier startBarrier = new CyclicBarrier(threadCount);
// 각 스레드: startBarrier.await(timeout, unit) → 모두 도달 시 일제히 출발
```

**3. 첫 스레드 예외 명시 노출 (silent fail 방지)**

스레드 내 `Throwable`을 `AtomicReference`에 캡처해 호출자에 `AssertionError`로 던진다.
캡처 안 하면 thread 내 NPE·HTTP 통신 오류·DB 예외가 모두 사라져 fail 원인이 깜깜하다.

```java
AtomicReference<Throwable> firstError = new AtomicReference<>();
// catch (Throwable t) { firstError.compareAndSet(null, t); }
// 종료 후: if (firstError.get() != null) throw new AssertionError(...);
```

**4. 타임아웃 — `awaitTermination(60s)` + `shutdownNow()`**

`done.await(30s)`는 IDE/CI 환경에서 빠듯할 수 있다. 60초 권장.
완료 후 반드시 `shutdownNow()`로 잔여 thread 정리.

**5. Thread 수 가이드라인**

| 정원 N에 대한 동시 thread | 권장 여부 | 비고 |
|--------------------------|----------|------|
| `N × 5~10` (권장) | ✅ | race 정확 재현 + 자원 안전. 정원 10 → 50~100 |
| `N × 10~30` | △ | 자원 부담 시작. CI worker에서 가능 |
| `N × 30+` | ❌ | CI timeout / 메모리 위험. 운영 부하 모사는 별도 도구로 |

**절대 상한**: 200~300 (Java thread stack 1MB × N + Spring 컨텍스트). 그 이상은 자원 부담.

**검증 후 정합성 확인** (PRD §6.2):
```sql
SELECT c.enrollment_count, COUNT(e.id) 
FROM courses c LEFT JOIN enrollments e ON c.id = e.course_id 
WHERE c.id = ? GROUP BY c.id
-- enrollment_count == COUNT 이어야 함
```

---

## 4. 도구 선택

| 도구 | 용도 | 사유 |
|------|------|------|
| JUnit 5 | 테스트 러너 | 표준 |
| AssertJ | 단언문 | 가독성 (`assertThat(...).isEqualTo(...)`) |
| Spring Boot Test | 통합 테스트 | 표준 |
| `@WebMvcTest` / `@DataJpaTest` | 슬라이스 | 컨테이너 부분 로딩으로 속도 확보 |
| H2 (test) | 통합/슬라이스 DB | 운영과 동일 (PRD 권장) |
| `MockMvc` | HTTP 검증 | RestTemplate보다 빠름, 컨테이너 부팅 불필요 |
| `awaitility` | 동시성 검증 보조 | 비동기 조건 대기 (선택) |

> Cucumber·Spock 등 BDD 전용 프레임워크는 도입하지 않는다 — Gherkin은 **명세 표현**용이며, 실제 테스트는 JUnit으로 작성하고 시나리오 ID로 매핑한다. 프레임워크 추가 비용 대비 이득이 작다.

---

## 5. 커버리지 목표

| 영역 | 목표 |
|------|------|
| 도메인 로직 (단위) | 90%+ 라인 |
| 비즈니스 규칙 분기 (단위 + 통합) | **100% 시나리오 커버** |
| Controller 매핑 | 주요 케이스 표의 모든 HTTP 코드 |
| Repository | 정렬·페이지네이션·유니크 제약·조건부 UPDATE 모두 검증 |

> **라인 커버리지보다 시나리오 커버가 우선**. 본 문서의 시나리오 카탈로그가 100% 매핑되면 실질적 커버는 충분하다.

---

## 6. 시나리오 ID 체계

[rules/documentation.md §5](./rules/documentation.md)의 시나리오 ID 룰을 본 프로젝트에 적용한다.

| 접두사 | 도메인 |
|-------|-------|
| `SC-USER-XX` | 회원 가입 |
| `SC-COURSE-XX` | 강의 등록 |
| `SC-COURSE-LIST-XX` | 강의 목록 조회 (`SC-COURSE-LIST-TIEBREAKER-XX` 포함) |
| `SC-ENROLL-XX` | 수강 신청 일반 |
| `SC-ENROLL-CONCURRENCY-XX` | 수강 신청 동시성 |
| `SC-ENROLL-IDEMPOTENT-XX` | 수강 신청 멱등성 (`SC-ENROLL-IDEMPOTENT-LARGE-XX` 포함) |
| `SC-ENROLL-PARTIAL-XX` | 수강 신청 부분 성공/실패 |
| `SC-ENROLL-DEDUP-XX` | 수강 신청 단일 요청 내 중복 |
| `SC-COMMON-XX` | 공통 — HTTP/Content-Type/Body 파싱 |

### 사용 규칙

- 시나리오 ID는 **본 문서가 단일 출처**.
- [api-spec.md](./api-spec.md)의 케이스 표에서 시나리오 ID로 역참조한다.
- 시나리오를 추가/제거할 때 매핑 표(§10, Part 4)도 함께 갱신한다.
- 번호는 Feature 내에서 2자리 시퀀스. 삭제된 번호는 재사용하지 않는다.

---

## 7. Gherkin 표기 규칙

[rules/documentation.md §5](./rules/documentation.md) 룰 재확인 + 본 프로젝트 추가 규약.

- **키워드는 영문**, **본문은 한국어**.
- 마크다운 코드블록 ` ```gherkin ` 안에 작성.
- 한 Feature는 다음 구조를 가진다:
  ```gherkin
  Feature: <기능명>
    <한 줄 설명>

    Background:
      Given <Feature 전체 공통 전제>

    Scenario: <시나리오 한 줄 요약> [SC-XXX-NN]
      Given ...
      When ...
      Then ...
      And ...
  ```
- **시나리오 제목 끝에 ID를 `[]`로 명시**한다 — 매핑 표 검색이 쉬워진다.
- 동시성 시나리오는 `Scenario: ... 동시성` 또는 명확한 표기로 일반 시나리오와 구분한다.

---

## 8. 시나리오 ↔ 테스트 매핑 원칙

각 시나리오는 **하나의 테스트 메서드와 1:1 매핑**된다.

### 명명 규약

- 테스트 메서드 이름은 시나리오 ID를 포함하거나 시나리오 제목과 동등 의미여야 한다.
- 권장: `void enroll_정원초과시_COURSE_FULL_반환_SC_ENROLL_CONCURRENCY_01()`
- 또는: 메서드 위 `@DisplayName("[SC-ENROLL-CONCURRENCY-01] 정원 초과 시 COURSE_FULL")`.

### 매핑 표

전체 매핑 표는 본 문서 **Part 4 §10**에 정리한다 — 시나리오가 모두 정의된 후에 한꺼번에 작성해야 누락이 없다.

---

## 9. User Feature — 회원 가입 시나리오

관련 API: [`POST /api/users`](./api-spec.md#41-post-apiusers--회원-가입). 관련 PRD: §5.1.

### 9.1 Feature 개요

```gherkin
Feature: 회원 가입
  신규 사용자가 시스템에 등록되어 강의 등록 또는 수강 신청을 할 수 있도록 한다.

  Background:
    Given 시스템에 등록된 회원이 없다
```

### 9.2 정상 케이스

```gherkin
Scenario: 수강생으로 정상 가입 [SC-USER-01]
  When 다음 정보로 가입을 요청하면
    | name   | email            | phone         | password | userType |
    | 홍길동 | hong@example.com | 010-1234-5678 | Pass12   | STUDENT  |
  Then 응답 코드는 201이다
  And 응답 본문의 id는 새로 발급된 양의 정수이다
  And 응답 본문에 password 필드가 포함되지 않는다
  And 응답 본문에 phone 필드가 포함되지 않는다
  And 응답 본문의 userType은 "STUDENT"이다

Scenario: 강사로 정상 가입 [SC-USER-05]
  When userType이 "INSTRUCTOR"인 정보로 가입을 요청하면
  Then 응답 코드는 201이다
  And 응답 본문의 userType은 "INSTRUCTOR"이다
  And 해당 회원은 강의 등록 권한(InstructorPolicy)을 갖는다
```

### 9.3 보안 검증

```gherkin
Scenario: 비밀번호는 평문으로 저장되지 않는다 [SC-USER-06]
  Given "Pass12" 비밀번호로 가입한 회원이 있다
  When DB의 users.password_hash 컬럼을 조회하면
  Then 값은 "Pass12"와 일치하지 않는다
  And 값은 BCrypt 해시 형식($2a$ 또는 $2b$로 시작하는 60자)이다
  And BCryptPasswordEncoder.matches("Pass12", 저장된 해시)는 true를 반환한다
```

> 본 시나리오는 PRD §5.1 "비밀번호는 평문으로 저장하지 않고 단방향 해시로 저장한다"의 직접 검증이다.

### 9.4 비밀번호 정책 위반 — 길이

```gherkin
Scenario Outline: 비밀번호 길이 정책 위반 [SC-USER-03]
  When 비밀번호가 "<password>"인 정보로 가입을 요청하면
  Then 응답 코드는 422이다
  And 에러 코드는 "PASSWORD_POLICY_VIOLATION"이다
  And 에러 메시지는 "<expectedReason>"의 의미를 포함한다

  Examples:
    | password    | length | expectedReason       |
    | "Ab1"       | 3      | 최소 6자 미만        |
    | "Abc12"     | 5      | 최소 6자 미만        |
    | "Abcd12345AB"| 11    | 최대 10자 초과       |
    | ""          | 0      | 빈 문자열            |
```

### 9.5 비밀번호 정책 위반 — 조합

```gherkin
Scenario Outline: 비밀번호 1종만 사용 시 거부 [SC-USER-03]
  When 비밀번호가 "<password>"인 정보로 가입을 요청하면
  Then 응답 코드는 422이다
  And 에러 코드는 "PASSWORD_POLICY_VIOLATION"이다

  Examples:
    | password | type     |
    | "abcdef" | 영소만   |
    | "ABCDEF" | 영대만   |
    | "123456" | 숫자만   |

Scenario Outline: 비밀번호 2종 이상 조합 시 통과 [SC-USER-07]
  When 비밀번호가 "<password>"인 정보로 가입을 요청하면
  Then 응답 코드는 201이다

  Examples:
    | password  | combination       |
    | "abcD12"  | 영소+영대+숫자    |
    | "abcdEF"  | 영소+영대         |
    | "abc123"  | 영소+숫자         |
    | "ABC123"  | 영대+숫자         |
```

> SC-USER-03은 길이(§9.4)와 조합(§9.5)을 모두 포함하는 그룹 ID. Outline 단위로 별도 테스트 메서드가 1:1 매핑된다 (§10 매핑 표 참조).

### 9.6 입력 검증 실패

```gherkin
Scenario Outline: 필수 필드 또는 형식 오류 [SC-USER-02]
  When <missingOrInvalidField>가 누락되거나 잘못된 정보로 가입을 요청하면
  Then 응답 코드는 400이다
  And 에러 코드는 "INVALID_REQUEST"이다
  And details.violations에 field "<violatedField>"가 포함된다

  Examples:
    | missingOrInvalidField   | violatedField | invalidValue       |
    | name 누락               | name          | (omitted)          |
    | name 51자 초과          | name          | "a" * 51           |
    | name trim 후 빈 문자열  | name          | "   "              |
    | email 누락              | email         | (omitted)          |
    | email 형식 오류         | email         | "not-an-email"     |
    | email 255자 초과        | email         | "a"*250 + "@x.co"  |
    | phone 누락              | phone         | (omitted)          |
    | phone 형식 오류         | phone         | "abcd"             |
    | userType 누락           | userType      | (omitted)          |
    | userType 잘못된 값      | userType      | "ADMIN"            |
```

> 길이 경계는 trim **후** 길이로 검증한다. `email`은 trim + lowercase 정규화 후 길이 검증.

### 9.7 이메일 중복

```gherkin
Scenario: 이미 등록된 이메일로 가입 시도 [SC-USER-04]
  Given "hong@example.com" 이메일로 가입된 회원이 있다
  When 같은 이메일 "hong@example.com"으로 가입을 요청하면
  Then 응답 코드는 409이다
  And 에러 코드는 "DUPLICATE_EMAIL"이다

Scenario: 이메일 정규화 — 대소문자·공백 무관 동일 이메일 인식 [SC-USER-04-CASE]
  Given "hong@example.com" 이메일로 가입된 회원이 있다
  When 이메일을 "  Hong@Example.com  "으로 가입을 요청하면
  Then 응답 코드는 409이다
  And 에러 코드는 "DUPLICATE_EMAIL"이다

  # 정책: trim + 소문자 정규화 후 비교 ([api-spec.md §4.1](./api-spec.md) 정규화 정책 참조)
```

> SC-USER-04-CASE는 이메일 정규화 정책의 직접 검증. `trim + lowercase` 정규화로 실수성 중복 가입을 차단하고 PRD §6.2 "이메일 유일성"의 실질을 충족한다.

### 9.8 동시 가입 — 이메일 유니크 제약 검증

```gherkin
Scenario: 동일 이메일로 동시 가입 시도 [SC-USER-CONCURRENCY-01]
  When "duplicate@example.com" 이메일로 2개의 요청이 동시에 도착하면
  Then 정확히 1건만 응답 코드 201을 받는다
  And 1건은 응답 코드 409 "DUPLICATE_EMAIL"을 받는다
  And users 테이블의 해당 이메일 레코드는 정확히 1개이다
```

> DB의 `UNIQUE (email)` 제약이 race condition을 방어한다. 애플리케이션 단의 사전 조회 검증만으로는 부족함을 검증.

---

## 10. Course Feature — 강의 등록 시나리오

관련 API: [`POST /api/courses`](./api-spec.md#42-post-apicourses--강의-등록). 관련 PRD: §5.2.

### 10.1 Feature 개요

```gherkin
Feature: 강의 등록
  강사 회원이 자신의 강의를 시스템에 등록하여 수강생들에게 노출시킨다.

  Background:
    Given 강사 회원 "김강사" (id=1, userType=INSTRUCTOR)이 등록되어 있다
    And 수강생 회원 "이수강" (id=2, userType=STUDENT)이 등록되어 있다
```

### 10.2 정상 등록

```gherkin
Scenario: 강사가 강의를 정상 등록 [SC-COURSE-01]
  When "김강사"가 다음 정보로 강의 등록을 요청하면
    | title       | maxCapacity | price |
    | 스프링 입문 | 10          | 50000 |
  Then 응답 코드는 201이다
  And 응답 본문의 instructor.id는 1이다
  And 응답 본문의 instructor.name은 "김강사"이다
  And 응답 본문의 enrollmentCount는 0이다
  And 응답 본문에 createdAt이 ISO-8601 형식으로 포함된다
```

### 10.3 강의 등록 즉시 노출 — PRD §5.2

```gherkin
Scenario: 강의는 등록 즉시 강의 목록에 노출된다 [SC-COURSE-05]
  Given 등록된 강의가 없다
  When "김강사"가 "스프링 입문" 강의를 등록하면
  And 그 직후 GET /api/courses를 호출하면
  Then 응답의 content 배열에 "스프링 입문"이 포함된다
  And 응답 항목의 instructor.name은 "김강사"이다
```

> PRD §5.2 "강의는 등록 즉시 수강생들에게 노출된다" + "강의에는 강사 정보가 함께 저장되어 강사명을 표시할 수 있어야 한다"의 직접 검증.

### 10.4 강사 정보 저장 — 강사명 표시

```gherkin
Scenario: 강의 응답에 강사 정보가 포함된다 [SC-COURSE-06]
  Given "김강사"가 등록한 "JPA 마스터하기" 강의가 있다
  When 해당 강의 등록 응답 또는 목록 조회 응답을 확인하면
  Then 강의 항목에 instructor.id와 instructor.name이 모두 포함된다
  And instructor.name은 "김강사"와 일치한다
```

### 10.5 권한 검증

```gherkin
Scenario: X-User-Id 헤더 누락 시 인증 실패 [SC-COURSE-03]
  When X-User-Id 헤더 없이 강의 등록을 요청하면
  Then 응답 코드는 401이다
  And 에러 코드는 "UNAUTHORIZED"이다

Scenario: 수강생은 강의를 등록할 수 없다 [SC-COURSE-04]
  When "이수강"(STUDENT)이 강의 등록을 요청하면
  Then 응답 코드는 403이다
  And 에러 코드는 "FORBIDDEN"이다
  And courses 테이블에 새 레코드가 생성되지 않는다
```

> SC-COURSE-04는 PRD §5.2 "수강생 회원은 강의를 등록할 수 없다 (권한 검증 필수)"의 직접 검증.

### 10.6 입력 검증 실패

```gherkin
Scenario Outline: 입력값 검증 실패 [SC-COURSE-02]
  When "김강사"가 다음 정보로 강의 등록을 요청하면
    | title         | maxCapacity   | price   |
    | <title>       | <maxCapacity> | <price> |
  Then 응답 코드는 <httpStatus>이다
  And 에러 코드는 "<errorCode>"이다
  And details.violations에 field "<violatedField>"가 포함된다

  Examples:
    | title       | maxCapacity | price | httpStatus | errorCode       | violatedField | 사유                  |
    | (omitted)   | 10          | 50000 | 400        | INVALID_REQUEST | title         | 필수 누락             |
    | "a"*101     | 10          | 50000 | 400        | INVALID_REQUEST | title         | 101자 초과            |
    | "   "       | 10          | 50000 | 400        | INVALID_REQUEST | title         | trim 후 빈 문자열     |
    | 스프링      | (omitted)   | 50000 | 400        | INVALID_REQUEST | maxCapacity   | 필수 누락             |
    | 스프링      | 10          |       | 400        | INVALID_REQUEST | price         | 필수 누락             |
    | 스프링      | 0           | 50000 | 400        | INVALID_REQUEST | maxCapacity   | 정원 양의 정수 위반   |
    | 스프링      | -1          | 50000 | 400        | INVALID_REQUEST | maxCapacity   | 음수 정원             |
    | 스프링      | 10          | -100  | 400        | INVALID_REQUEST | price         | 음수 가격             |
```

### 10.7 가격 0원 허용 (무료 강의)

```gherkin
Scenario: 가격 0원 강의 등록 가능 [SC-COURSE-07]
  When "김강사"가 price=0인 강의 등록을 요청하면
  Then 응답 코드는 201이다
  And 응답 본문의 price는 0이다
```

> PRD §5.2 "가격: 0 이상의 정수" — 0 자체는 허용. 음수만 거부 (SC-COURSE-02 참조).

---

## 11. Course Listing Feature — 강의 목록 조회 시나리오

관련 API: [`GET /api/courses`](./api-spec.md#43-get-apicourses--강의-목록-조회). 관련 PRD: §5.3.1.

### 11.1 Feature 개요

```gherkin
Feature: 강의 목록 조회
  사용자가 수강 가능한 강의를 정렬·페이지네이션으로 탐색할 수 있도록 한다.

  Background:
    Given 강사 "김강사"(id=1)가 등록되어 있다
```

### 11.2 정상 조회 — 기본 정렬 (recent)

```gherkin
Scenario: 정렬·페이지 파라미터 없이 호출 시 최근 등록순으로 반환 [SC-COURSE-LIST-01]
  Given 다음 강의들이 시간 순서로 등록되어 있다
    | id  | title  | createdAt           |
    | 100 | 강의 A | 2026-04-01T10:00:00Z |
    | 101 | 강의 B | 2026-04-15T10:00:00Z |
    | 102 | 강의 C | 2026-04-30T10:00:00Z |
  When GET /api/courses를 파라미터 없이 호출하면
  Then 응답 코드는 200이다
  And content는 [강의 C, 강의 B, 강의 A] 순서이다
  And page는 0, size는 20이다
  And totalElements는 3이다
```

### 11.3 결과 없음

```gherkin
Scenario: 등록된 강의가 없을 때 [SC-COURSE-LIST-02]
  Given 등록된 강의가 없다
  When GET /api/courses를 호출하면
  Then 응답 코드는 200이다
  And content는 빈 배열이다
  And totalElements는 0이다
  And totalPages는 0이다
```

### 11.4 잘못된 파라미터

```gherkin
Scenario Outline: 페이지네이션·정렬 파라미터 오류 [SC-COURSE-LIST-03]
  When GET /api/courses를 "<query>"로 호출하면
  Then 응답 코드는 400이다
  And 에러 코드는 "INVALID_PAGE_PARAMETER"이다

  Examples:
    | query              | 사유                |
    | ?page=-1           | 음수 페이지         |
    | ?size=0            | size 1 미만         |
    | ?size=101          | size 100 초과       |
    | ?sort=unknown      | 미지원 정렬 옵션    |
    | ?page=abc          | 정수 아님           |
```

### 11.5 정렬 — 최근 등록순

```gherkin
Scenario: sort=recent 명시 시 최근 등록순 [SC-COURSE-LIST-04]
  Given 강의 A, B, C가 시간 순서로 등록되어 있다
  When GET /api/courses?sort=recent를 호출하면
  Then content는 [C, B, A] 순서이다
```

### 11.6 정렬 — 신청자 많은 순

```gherkin
Scenario: sort=popular 시 신청자 수 내림차순 [SC-COURSE-LIST-05]
  Given 강의 A의 enrollment_count는 5이다
  And 강의 B의 enrollment_count는 8이다
  And 강의 C의 enrollment_count는 2이다
  When GET /api/courses?sort=popular를 호출하면
  Then content는 [B, A, C] 순서이다
  And 각 항목의 enrollmentCount가 응답에 포함된다
```

### 11.7 정렬 — 신청률 높은 순

```gherkin
Scenario: sort=rate 시 신청률 내림차순 [SC-COURSE-LIST-06]
  Given 다음 강의들이 등록되어 있다
    | id  | maxCapacity | enrollmentCount | rate |
    | 100 | 10          | 5               | 0.50 |
    | 101 | 20          | 18              | 0.90 |
    | 102 | 100         | 30              | 0.30 |
  When GET /api/courses?sort=rate를 호출하면
  Then content는 [101, 100, 102] 순서이다
```

> 신청률 = `enrollment_count / max_capacity`. 풀 스캔 정렬. [erd.md §5](./erd.md) 참조.

### 11.8 페이지네이션

```gherkin
Scenario: 1페이지당 20개 반환 [SC-COURSE-LIST-07]
  Given 25개의 강의가 등록되어 있다
  When GET /api/courses?page=0&size=20을 호출하면
  Then content의 길이는 20이다
  And totalElements는 25이다
  And totalPages는 2이다

Scenario: 마지막 페이지 [SC-COURSE-LIST-08]
  Given 25개의 강의가 등록되어 있다
  When GET /api/courses?page=1&size=20을 호출하면
  Then content의 길이는 5이다
  And page는 1이다

Scenario: 데이터 범위를 벗어난 페이지 [SC-COURSE-LIST-08-OOR]
  Given 25개의 강의가 등록되어 있다
  When GET /api/courses?page=99를 호출하면
  Then 응답 코드는 200이다
  And content는 빈 배열이다
  And totalElements는 25이다
```

### 11.9 응답 항목 필수 정보 — PRD §5.3.1

```gherkin
Scenario: 각 강의 항목은 PRD가 명시한 5가지 정보를 포함한다 [SC-COURSE-LIST-09]
  Given 강의 1개가 등록되어 있다
  When GET /api/courses를 호출하면
  Then content[0]는 다음 필드를 모두 포함한다
    | field            | 설명             |
    | title            | 강의명           |
    | price            | 가격             |
    | instructor.name  | 강사명           |
    | enrollmentCount  | 현재 신청자 수   |
    | maxCapacity      | 최대 수강 인원수 |
```

> PRD §5.3.1 표시 정보 5가지 직접 검증.

### 11.10 정렬·페이지네이션 결합

```gherkin
Scenario: 정렬과 페이지네이션을 함께 적용 [SC-COURSE-LIST-COMBO-01]
  Given 50개의 강의가 등록되어 있다
  And enrollment_count가 모두 다른 값으로 분포되어 있다
  When GET /api/courses?sort=popular&page=1&size=10을 호출하면
  Then content의 길이는 10이다
  And content는 enrollment_count 내림차순 11~20위에 해당하는 강의들이다
```

### 11.11 정렬 tiebreaker — 동률 결정성

```gherkin
Scenario: 정렬 1차 키 동률 시 다단 tiebreaker로 결정적 순서 [SC-COURSE-LIST-TIEBREAKER-01]
  Given 다음 강의들이 등록되어 있다 (모두 enrollment_count=0)
    | id  | title  | createdAt              |
    | 100 | 강의 A | 2026-04-01T10:00:00Z   |
    | 101 | 강의 B | 2026-04-15T10:00:00Z   |
    | 102 | 강의 C | 2026-04-15T10:00:00Z   |
    | 103 | 강의 D | 2026-04-30T10:00:00Z   |
  When GET /api/courses?sort=popular을 호출하면
  Then content는 [D, C, B, A] 순서이다
  # 1차 enrollment_count 동률 → 2차 created_at DESC → [D, B/C, A]
  # B/C는 created_at 동률 → 3차 id DESC → C(102), B(101)

Scenario: 페이지네이션에서 동률 강의 중복·누락 없음 [SC-COURSE-LIST-TIEBREAKER-02]
  Given 25개의 강의가 모두 enrollment_count=0으로 등록되어 있다
  When GET /api/courses?sort=popular&page=0&size=10
  And  GET /api/courses?sort=popular&page=1&size=10
  And  GET /api/courses?sort=popular&page=2&size=10을 호출하면
  Then 세 페이지 응답의 content를 합치면 정확히 25개의 서로 다른 강의이다
  And 중복 또는 누락이 없다
```

> 1차 키 동률(특히 신규 강의 다수 시 `enrollment_count=0` 또는 `rate=0` 흔함) 환경에서도 `created_at DESC, id DESC` 다단 tiebreaker로 페이지 안정성 보장. [api-spec.md §4.3](./api-spec.md) 참조.

### 11.12 N+1 미발생 보장

```gherkin
Scenario: 강의 목록 조회는 단일 쿼리로 instructor 정보를 함께 가져온다 [SC-COURSE-LIST-NPLUS1-01]
  Given 강사 1명이 강의 5개를 등록했다
  And spring.jpa.properties.hibernate.generate_statistics=true 설정이 활성화되어 있다
  When GET /api/courses 호출 직전 Hibernate Statistics를 clear하고
  When GET /api/courses?size=20을 호출한 직후 PrepareStatementCount를 측정하면
  Then 카운트는 정확히 2이다 (목록 1 + Page totalElements count 1)
  And 강의 수가 5에서 50으로 늘어나도 카운트는 2를 유지한다
```

> [coding.md §13.2](./rules/coding.md)의 DTO Projection 1순위 정책의 직접 검증.
> 도구: Hibernate `Statistics.getPrepareStatementCount()`. 외부 라이브러리 의존성 없음.

---

## 12. Enrollment Feature — 수강 신청 시나리오

관련 API: [`POST /api/enrollments`](./api-spec.md#44-post-apienrollments--수강-신청). 관련 PRD: §5.3.2.
동시성·멱등성 정책 정의: [concurrency.md](./concurrency.md).

### 12.1 Feature 개요

```gherkin
Feature: 수강 신청
  로그인 회원이 한 번의 요청으로 다수의 강의를 선착순 신청한다.
  인기 강의 폭주 시에도 정원 초과 없이 정확한 선착순 처리를 보장한다.

  Background:
    Given 강사 "김강사"(id=1, INSTRUCTOR)이 등록되어 있다
    And 수강생 "이수강"(id=2, STUDENT)이 등록되어 있다
    And 수강생 "박수강"(id=3, STUDENT)이 등록되어 있다
```

### 12.2 일반 시나리오

```gherkin
Scenario: 다수 강의 전체 성공 [SC-ENROLL-01]
  Given 강의 100, 101, 102가 모두 정원 여유가 있다
  When "이수강"이 courseIds=[100, 101, 102]로 신청을 요청하면
  Then 응답 코드는 200이다
  And results 배열의 길이는 3이다
  And 모든 results[].status는 "SUCCESS"이다
  And summary.succeeded는 3, failed는 0, total은 3이다
  And enrollments 테이블에 정확히 3개의 레코드가 생성된다

Scenario: 모든 강의가 정원 초과 [SC-ENROLL-02]
  Given 강의 100, 101이 모두 정원이 가득 찼다
  When "이수강"이 courseIds=[100, 101]로 신청을 요청하면
  Then 응답 코드는 200이다
  And 모든 results[].status는 "FAILED"이다
  And 모든 results[].errorCode는 "COURSE_FULL"이다
  And summary.succeeded는 0이다
  And enrollments 테이블에 새 레코드가 생성되지 않는다

Scenario: 강사도 다른 강사의 강의를 신청할 수 있다 [SC-ENROLL-06]
  Given 강사 "박강사"(id=4)가 등록한 강의 200이 있다
  When "김강사"(id=1, INSTRUCTOR)가 courseIds=[200]으로 신청을 요청하면
  Then 응답 코드는 200이다
  And results[0].status는 "SUCCESS"이다

Scenario: 강사가 자기 자신의 강의를 신청할 수 있다 [SC-ENROLL-07]
  Given "김강사"(id=1)가 등록한 강의 100이 있다
  When "김강사"가 courseIds=[100]으로 신청을 요청하면
  Then 응답 코드는 200이다
  And results[0].status는 "SUCCESS"이다
```

> SC-ENROLL-06, 07은 PRD §5.3.2 "강사 회원도 수강 신청이 가능. 자신의 강의 신청 가능 여부는 정책에 따라 결정 — 본 PRD에서는 허용 가정"의 직접 검증.

### 12.3 입력 검증 / 인증 / 존재 검증

```gherkin
Scenario Outline: 요청 입력 검증 실패 [SC-ENROLL-03]
  When "이수강"이 courseIds="<courseIds>"로 신청을 요청하면
  Then 응답 코드는 400이다
  And 에러 코드는 "INVALID_REQUEST"이다

  Examples:
    | courseIds      | 사유                       |
    | (omitted)      | courseIds 누락             |
    | []             | 빈 배열                    |
    | [...51개]      | 50개 초과                  |
    | ["abc"]        | 정수 아닌 ID               |
    | [100, 0]       | 0 포함 (@Positive 위반)    |
    | [100, -1]      | 음수 포함 (@Positive 위반) |
    | [100, null]    | null 포함 (@NotNull 위반)  |

Scenario Outline: X-User-Id 인증 실패 [SC-ENROLL-04]
  When X-User-Id가 "<header>" 상태로 신청을 요청하면
  Then 응답 코드는 401이다
  And 에러 코드는 "UNAUTHORIZED"이다
  And details.reason은 "<reason>"이다

  Examples:
    | header       | reason          |
    | (omitted)    | MISSING         |
    | "abc"        | INVALID_FORMAT  |
    | "-1"         | INVALID_FORMAT  |
    | "0"          | INVALID_FORMAT  |
    | ""           | INVALID_FORMAT  |
    | "999999"     | USER_NOT_FOUND  |

Scenario: 존재하지 않는 강의 ID 포함 [SC-ENROLL-05]
  Given 강의 100은 존재하지만 강의 999는 존재하지 않는다
  When "이수강"이 courseIds=[100, 999]로 신청을 요청하면
  Then 응답 코드는 200이다
  And results의 courseId=100 항목은 status="SUCCESS"이다
  And results의 courseId=999 항목은 status="FAILED", errorCode="COURSE_NOT_FOUND"이다
```

> 존재하지 않는 강의는 **요청 전체 실패가 아닌 강의별 실패**로 처리한다 — 부분 성공/실패 정책의 일관성 유지 (SC-ENROLL-PARTIAL-01과 같은 모델).

### 12.4 부분 성공/실패 — PRD §5.3.2

```gherkin
Scenario: 다수 강의 신청 중 일부 성공·일부 실패 [SC-ENROLL-PARTIAL-01]
  Given 강의 100은 정원 여유가 있다
  And 강의 101은 정원이 가득 찼다
  And 강의 102는 "이수강"이 이미 신청한 강의이다
  When "이수강"이 courseIds=[100, 101, 102]로 신청을 요청하면
  Then 응답 코드는 200이다
  And results의 courseId=100 항목은 status="SUCCESS", enrollmentId가 발급된다
  And results의 courseId=101 항목은 status="FAILED", errorCode="COURSE_FULL"이다
  And results의 courseId=102 항목은 status="FAILED", errorCode="DUPLICATE_ENROLLMENT"이다
  And summary.succeeded는 1, failed는 2, total은 3이다
  And 강의 100의 enrollment_count는 1만큼 증가한다
  And 강의 101, 102의 enrollment_count는 변하지 않는다
```

> PRD §5.3.2 "다중 강의 신청 시 일부는 성공하고 일부는 실패할 수 있다 → 부분 성공/실패에 대한 응답 형식이 명확해야 한다"의 직접 검증.

### 12.5 단일 요청 내 중복 courseId

```gherkin
Scenario: 단일 요청 내 동일 courseId 중복 — 첫 건 성공, 나머지 DUPLICATE [SC-ENROLL-DEDUP-01]
  Given 강의 100은 정원 여유가 있고 "이수강"은 신청 이력이 없다
  When "이수강"이 courseIds=[100, 100, 101]로 신청을 요청하면
  Then 응답 코드는 200이다
  And results의 길이는 3이다 (입력↔응답 1:1 매핑 보존)
  And results[0]은 courseId=100, status="SUCCESS"이다
  And results[1]은 courseId=100, status="FAILED", errorCode="DUPLICATE_ENROLLMENT"이다
  And results[2]은 courseId=101, status="SUCCESS"이다
  And summary는 total=3, succeeded=2, failed=1이다
  And 강의 100의 enrollment_count는 1만큼만 증가한다
  And enrollments 테이블에 (이수강, 100) 레코드는 정확히 1개이다
```

> dedup을 서버에서 silent 처리하지 않음 — DB 유니크 제약 `(user_id, course_id)`이 두 번째 100을 자연스럽게 차단. 입력↔응답 1:1 매핑이 보존되어 클라이언트가 결과를 인덱스 기반으로 처리 가능. [api-spec.md §4.4](./api-spec.md) 참조.

### 12.6 동시성 시나리오 ⚠️ 핵심

```gherkin
Scenario: 정원 10명 강의에 동시 100건 신청 시 정확히 10건만 성공 [SC-ENROLL-CONCURRENCY-01]
  Given 강의 100의 max_capacity는 10이고 현재 enrollment_count는 0이다
  And 100명의 서로 다른 수강생이 등록되어 있다
  When 100명이 동시에 강의 100을 신청하면
  Then 정확히 10건의 응답이 status="SUCCESS"이다
  And 90건의 응답이 errorCode="COURSE_FULL"이다
  And 강의 100의 enrollment_count는 10이다
  And enrollments 테이블에 강의 100에 대한 레코드는 정확히 10개이다

Scenario: 동일 회원이 같은 강의를 동시에 신청 시 1건만 성공 [SC-ENROLL-CONCURRENCY-02]
  Given 강의 100의 정원이 충분하다
  When "이수강"이 강의 100을 동시에 5번 신청하면
  Then 정확히 1건이 status="SUCCESS"이다
  And 4건이 errorCode="DUPLICATE_ENROLLMENT" 또는 "IDEMPOTENT_REQUEST_PROCESSING"이다
  And enrollments 테이블에 (이수강, 100) 레코드는 정확히 1개이다
  And 강의 100의 enrollment_count는 1만큼만 증가한다

Scenario: 다수 회원이 다수 강의를 동시 신청 시 데드락 미발생 [SC-ENROLL-CONCURRENCY-03]
  Given 정원이 충분한 강의 100, 101, 102가 있다
  And 50명의 수강생이 등록되어 있다
  When 각 수강생이 [100, 101, 102]를 무작위 순서로 동시에 신청하면
  Then 모든 요청이 5초 이내에 응답을 받는다
  And 데드락 또는 락 타임아웃 예외가 발생하지 않는다
  And enrollments 테이블의 총 레코드 수는 50 × 3 = 150이다
```

> SC-ENROLL-CONCURRENCY-01은 PRD §5.3.2 "정원 초과가 절대 발생하지 않아야 한다 (over-booking 방지)"의 직접 검증.
> SC-ENROLL-CONCURRENCY-03은 조건부 UPDATE의 데드락 회피 특성 검증. [concurrency.md §2.2](./concurrency.md) 참조.

### 12.7 멱등성 시나리오

```gherkin
Scenario: 동일 멱등키 재요청 시 저장된 응답 반환 [SC-ENROLL-IDEMPOTENT-01]
  Given "이수강"이 Idempotency-Key="abc-123"으로 강의 100을 신청하여 성공한 이력이 있다
  And 신청 직후 강의 100의 enrollment_count는 1이다
  When "이수강"이 동일 Idempotency-Key="abc-123"과 동일 본문으로 다시 요청하면
  Then 응답 코드는 200이다
  And 응답 본문은 첫 번째 응답과 바이트 단위로 동일하다
  And 강의 100의 enrollment_count는 여전히 1이다 (증가하지 않음)
  And enrollments 테이블에 새 레코드가 생성되지 않는다

Scenario Outline: 동일 멱등키 + 다른 본문 → 422 (byte-equal 비교) [SC-ENROLL-IDEMPOTENT-02]
  Given "이수강"이 Idempotency-Key="abc-123"으로 <firstBody>로 신청한 이력이 있다
  When "이수강"이 동일 Idempotency-Key="abc-123"으로 <secondBody>로 신청하면
  Then 응답 코드는 422이다
  And 에러 코드는 "IDEMPOTENT_REQUEST_MISMATCH"이다

  Examples:
    | firstBody             | secondBody             | 사유                          |
    | courseIds=[100]       | courseIds=[101]        | 강의 ID 다름                  |
    | courseIds=[100, 101]  | courseIds=[101, 100]   | 순서만 다름 (byte-equal 비교) |
    | courseIds=[100]       | courseIds=[100, 200]   | 길이 다름                     |

Scenario: 처리 중인 멱등키 재요청 [SC-ENROLL-IDEMPOTENT-03]
  Given "이수강"이 Idempotency-Key="abc-123"으로 요청을 보냈고 처리 중이다 (IN_PROGRESS)
  When 동일 Idempotency-Key로 동일 본문 요청이 다시 도착하면
  Then 응답 코드는 409이다
  And 에러 코드는 "IDEMPOTENT_REQUEST_PROCESSING"이다

Scenario Outline: 멱등키 형식 오류 [SC-ENROLL-IDEMPOTENT-04]
  When Idempotency-Key가 "<key>"인 신청 요청을 보내면
  Then 응답 코드는 400이다
  And 에러 코드는 "INVALID_IDEMPOTENCY_KEY"이다

  Examples:
    | key                     | 사유          |
    | (301자 문자열)          | 300자 초과    |
    | "key with space"        | 공백 포함     |
    | ""                      | 빈 문자열     |

Scenario: TTL 만료 후 동일 키 재사용 [SC-ENROLL-IDEMPOTENT-05]
  Given "이수강"이 Idempotency-Key="abc-123"으로 25시간 전에 신청한 이력이 있다
  When 동일 키로 새 신청을 요청하면
  Then 캐시된 응답을 반환하지 않고 새로 처리한다
  And 응답 코드는 200이고 정상 처리 결과가 반환된다

Scenario: IN_PROGRESS 상태가 30초 초과 시 stale 처리 [SC-ENROLL-IDEMPOTENT-06]
  Given Idempotency-Key="abc-123"의 IN_PROGRESS 레코드가 31초 전에 생성되어 있다
  When 동일 키로 동일 본문 요청이 도착하면
  Then 409가 아닌 새 처리로 진행한다 (stale 정리 후 재처리)
  And 정상 응답이 반환된다

Scenario: 응답 16KB 초과 시 캐시 미적용 → R3로 정합성 방어 [SC-ENROLL-IDEMPOTENT-LARGE-01]
  Given "이수강"이 Idempotency-Key="big-key"로 50개 강의를 신청한 응답이 16KB를 초과하는 상황이다
  And 1차 요청은 처리 완료되어 50개 강의의 enrollment_count가 모두 1씩 증가한 상태이다
  When "이수강"이 동일 Idempotency-Key="big-key"와 동일 본문으로 다시 요청하면
  Then 응답 코드는 200이다
  And idempotency_keys 테이블의 response_body 컬럼은 NULL이다 (16KB 초과로 캐시 미저장)
  And 두 번째 응답의 모든 results[].status는 "FAILED"이다
  And 두 번째 응답의 모든 results[].errorCode는 "DUPLICATE_ENROLLMENT"이다 (R3 방어 동작)
  And 50개 강의 모두 enrollment_count가 추가 증가하지 않는다
  And enrollments 테이블의 (이수강, courseId) 레코드는 각 강의당 정확히 1개를 유지한다
```

> SC-ENROLL-IDEMPOTENT-05, 06은 [concurrency.md §3.4](./concurrency.md)의 TTL/타임아웃 정책 직접 검증.
> SC-ENROLL-IDEMPOTENT-LARGE-01은 [concurrency.md §3.5](./concurrency.md)의 응답 본문 상한 정책 + R3(DB 유니크 제약)이 캐시 미적용 시에도 정합성을 방어함을 검증. 3중 방어막의 독립성 입증.

### 12.8 정합성 검증 — PRD §6.2

```gherkin
Scenario: 카운터와 실제 신청 레코드 수의 일치 [SC-ENROLL-INTEGRITY-01]
  Given 동시성·부분 실패 등 다양한 신청 시나리오가 실행된 후
  When 다음 쿼리를 실행하면
    """
    SELECT c.id, c.enrollment_count, COUNT(e.id) AS actual
    FROM courses c LEFT JOIN enrollments e ON c.id = e.course_id
    GROUP BY c.id
    HAVING c.enrollment_count <> COUNT(e.id)
    """
  Then 결과 행이 0개이다 (모든 강의의 카운터와 실제 레코드가 일치)
```

> PRD §6.2 "강의 신청자 수와 실제 신청 레코드 수의 일치"의 직접 검증.

---

## 13. Common Feature — HTTP / Body 파싱 시나리오

관련 API: 모든 POST 엔드포인트 공통. 정책 정의: [api-spec.md §3](./api-spec.md) (`INVALID_REQUEST` 코드의 HTTP 400/415 양쪽 적용 + `details.reason` 힌트).

### 13.1 Feature 개요

```gherkin
Feature: HTTP 레벨 입력 검증
  Content-Type, JSON 파싱 등 모든 POST API 공통의 HTTP 레이어 검증.
  Spring 기본 동작(HttpMessageNotReadableException, HttpMediaTypeNotSupportedException)을
  우리 에러 응답 형식 ({code, message, details})으로 변환한다.
```

### 13.2 Content-Type 처리

```gherkin
Scenario Outline: 미지원 Content-Type → 415 [SC-COMMON-CONTENT-TYPE-01]
  When POST /api/users에 Content-Type "<contentType>"으로 요청을 보내면
  Then 응답 코드는 415이다
  And 에러 코드는 "INVALID_REQUEST"이다
  And details.reason은 "UNSUPPORTED_MEDIA_TYPE"이다

  Examples:
    | contentType         |
    | (헤더 누락)          |
    | text/plain           |
    | application/xml      |
```

### 13.3 Malformed JSON / 빈 본문

```gherkin
Scenario Outline: 본문 파싱 실패 → 400 [SC-COMMON-MALFORMED-01]
  When POST /api/users에 Content-Type=application/json으로 "<body>"를 전송하면
  Then 응답 코드는 400이다
  And 에러 코드는 "INVALID_REQUEST"이다
  And details.reason은 "<reason>"이다

  Examples:
    | body                  | reason          |
    | (빈 본문)              | EMPTY_BODY      |
    | { "name": "홍         | MALFORMED_BODY  |
    | { name: 홍길동 }       | MALFORMED_BODY  |
    | not-a-json            | MALFORMED_BODY  |
```

> 본 시나리오는 모든 POST API에 공통 적용. `/api/users`를 대표 엔드포인트로 검증하되, 통합 테스트에서 `/api/courses`, `/api/enrollments`도 동일 동작을 spot check.

---

## 14. 시나리오 ↔ 테스트 매핑

### 14.1 매핑 원칙

- 각 시나리오는 **하나의 테스트 메서드와 1:1 매핑**된다.
- 테스트 메서드 위에 `@DisplayName("[SC-XXX-NN] 한국어 제목")` 명시.
- Scenario Outline은 **Parameterized Test 1개**에 매핑되며, Examples 행 수만큼 케이스가 실행된다.

### 14.2 전체 매핑 표

#### Domain: User

| 시나리오 ID | 테스트 클래스 | 테스트 메서드 | 레이어 |
|------------|--------------|--------------|--------|
| `SC-USER-01` | `UserSignUpIntegrationTest` | `signUp_수강생_정상_가입` | 통합 |
| `SC-USER-02` | `UserSignUpControllerTest` | `signUp_입력_검증_실패` (Parameterized) | 슬라이스 |
| `SC-USER-03` | `PasswordPolicyTest` + `UserSignUpControllerTest` | 단위 + 슬라이스 (Parameterized) | 단위/슬라이스 |
| `SC-USER-04` | `UserSignUpIntegrationTest` | `signUp_이메일_중복시_409` | 통합 |
| `SC-USER-04-CASE` | `UserSignUpIntegrationTest` | `signUp_이메일_정규화_후_중복_409` | 통합 |
| `SC-USER-05` | `UserSignUpIntegrationTest` | `signUp_강사로_정상_가입` | 통합 |
| `SC-USER-06` | `PasswordHashingTest` | `password_평문_저장_금지` | 통합 |
| `SC-USER-07` | `PasswordPolicyTest` | `password_2종_조합_통과` (Parameterized) | 단위 |
| `SC-USER-CONCURRENCY-01` | `UserSignUpConcurrencyTest` | `signUp_동시_가입_시_이메일_유니크` | 동시성 |

#### Domain: Course (등록)

| 시나리오 ID | 테스트 클래스 | 테스트 메서드 | 레이어 |
|------------|--------------|--------------|--------|
| `SC-COURSE-01` | `CourseRegisterIntegrationTest` | `register_정상_등록` | 통합 |
| `SC-COURSE-02` | `CourseRegisterControllerTest` | `register_입력_검증_실패` (Parameterized) | 슬라이스 |
| `SC-COURSE-03` | `CourseRegisterControllerTest` | `register_X_User_Id_누락` | 슬라이스 |
| `SC-COURSE-04` | `CourseRegisterIntegrationTest` | `register_수강생_권한_거부` | 통합 |
| `SC-COURSE-05` | `CourseRegisterIntegrationTest` | `register_등록_즉시_목록에_노출` | 통합 |
| `SC-COURSE-06` | `CourseRegisterIntegrationTest` | `register_응답에_강사_정보_포함` | 통합 |
| `SC-COURSE-07` | `CourseRegisterIntegrationTest` | `register_가격_0원_허용` | 통합 |

#### Domain: Course (목록 조회)

| 시나리오 ID | 테스트 클래스 | 테스트 메서드 | 레이어 |
|------------|--------------|--------------|--------|
| `SC-COURSE-LIST-01` | `CourseListIntegrationTest` | `list_기본_정렬_recent` | 통합 |
| `SC-COURSE-LIST-02` | `CourseListIntegrationTest` | `list_결과_없음` | 통합 |
| `SC-COURSE-LIST-03` | `CourseListControllerTest` | `list_파라미터_오류` (Parameterized) | 슬라이스 |
| `SC-COURSE-LIST-04` | `CourseListRepositoryTest` | `list_sort_recent_정렬` | 슬라이스 |
| `SC-COURSE-LIST-05` | `CourseListRepositoryTest` | `list_sort_popular_정렬` | 슬라이스 |
| `SC-COURSE-LIST-06` | `CourseListRepositoryTest` | `list_sort_rate_정렬` | 슬라이스 |
| `SC-COURSE-LIST-07` | `CourseListIntegrationTest` | `list_페이지당_20개` | 통합 |
| `SC-COURSE-LIST-08` | `CourseListIntegrationTest` | `list_마지막_페이지` | 통합 |
| `SC-COURSE-LIST-08-OOR` | `CourseListIntegrationTest` | `list_범위_초과_페이지` | 통합 |
| `SC-COURSE-LIST-09` | `CourseListIntegrationTest` | `list_응답_필수_필드_5개` | 통합 |
| `SC-COURSE-LIST-COMBO-01` | `CourseListIntegrationTest` | `list_정렬과_페이지네이션_결합` | 통합 |
| `SC-COURSE-LIST-TIEBREAKER-01` | `CourseListRepositoryTest` | `list_정렬_동률_시_다단_tiebreaker` | 슬라이스 |
| `SC-COURSE-LIST-TIEBREAKER-02` | `CourseListIntegrationTest` | `list_페이지네이션_동률_중복_누락_없음` | 통합 |
| `SC-COURSE-LIST-NPLUS1-01` | `CourseListNPlusOneTest` | `list_N_plus_1_미발생_검증` | 통합 |

#### Domain: Enrollment

| 시나리오 ID | 테스트 클래스 | 테스트 메서드 | 레이어 |
|------------|--------------|--------------|--------|
| `SC-ENROLL-01` | `EnrollmentIntegrationTest` | `enroll_다수_강의_전체_성공` | 통합 |
| `SC-ENROLL-02` | `EnrollmentIntegrationTest` | `enroll_모두_정원_초과` | 통합 |
| `SC-ENROLL-03` | `EnrollmentControllerTest` | `enroll_입력_검증_실패` (Parameterized) | 슬라이스 |
| `SC-ENROLL-04` | `EnrollmentControllerTest` | `enroll_X_User_Id_인증_실패` (Parameterized) | 슬라이스 |
| `SC-ENROLL-05` | `EnrollmentIntegrationTest` | `enroll_존재하지_않는_강의_부분_실패` | 통합 |
| `SC-ENROLL-06` | `EnrollmentIntegrationTest` | `enroll_강사도_신청_가능` | 통합 |
| `SC-ENROLL-07` | `EnrollmentIntegrationTest` | `enroll_자신의_강의_신청_가능` | 통합 |
| `SC-ENROLL-PARTIAL-01` | `EnrollmentIntegrationTest` | `enroll_부분_성공_실패_응답_구조` | 통합 |
| `SC-ENROLL-DEDUP-01` | `EnrollmentIntegrationTest` | `enroll_단일_요청_내_중복_courseId` | 통합 |
| `SC-ENROLL-CONCURRENCY-01` | `EnrollmentConcurrencyTest` | `enroll_정원_10_동시_100건` | 동시성 |
| `SC-ENROLL-CONCURRENCY-02` | `EnrollmentConcurrencyTest` | `enroll_동일_회원_동시_중복_방어` | 동시성 |
| `SC-ENROLL-CONCURRENCY-03` | `EnrollmentConcurrencyTest` | `enroll_다수_강의_동시_데드락_미발생` | 동시성 |
| `SC-ENROLL-IDEMPOTENT-01` | `EnrollmentIdempotencyTest` | `enroll_동일_키_재요청_캐시_반환` | 통합 |
| `SC-ENROLL-IDEMPOTENT-02` | `EnrollmentIdempotencyTest` | `enroll_동일_키_다른_본문_422` | 통합 |
| `SC-ENROLL-IDEMPOTENT-03` | `EnrollmentIdempotencyTest` | `enroll_처리중_재요청_409` | 통합 |
| `SC-ENROLL-IDEMPOTENT-04` | `EnrollmentControllerTest` | `enroll_멱등키_형식_오류` (Parameterized) | 슬라이스 |
| `SC-ENROLL-IDEMPOTENT-05` | `EnrollmentIdempotencyTest` | `enroll_TTL_만료_후_재처리` | 통합 |
| `SC-ENROLL-IDEMPOTENT-06` | `EnrollmentIdempotencyTest` | `enroll_IN_PROGRESS_30초_초과_stale_처리` | 통합 |
| `SC-ENROLL-IDEMPOTENT-LARGE-01` | `EnrollmentIdempotencyTest` | `enroll_응답_16KB_초과_캐시_미적용_R3_방어` | 통합 |
| `SC-ENROLL-INTEGRITY-01` | `EnrollmentIntegrityTest` | `enroll_카운터와_레코드_일치` | 통합 |

#### Domain: Common (HTTP / Body 파싱)

| 시나리오 ID | 테스트 클래스 | 테스트 메서드 | 레이어 |
|------------|--------------|--------------|--------|
| `SC-COMMON-CONTENT-TYPE-01` | `HttpRequestValidationTest` | `request_미지원_Content_Type_415` (Parameterized) | 슬라이스 |
| `SC-COMMON-MALFORMED-01` | `HttpRequestValidationTest` | `request_본문_파싱_실패_400` (Parameterized) | 슬라이스 |

### 14.3 PRD 평가 기준 ↔ 시나리오 매핑

PRD §10의 평가 항목과 본 카탈로그의 직접 대응.

| PRD 평가 기준 | 대응 시나리오 |
|--------------|--------------|
| 모든 요구사항이 구현되었는가 | 본 카탈로그 전체 (PRD §5.x → SC-XXX 1:1 매핑) |
| 예외 상황이 충분히 고려되었는가 | 모든 `Scenario Outline` (입력 검증·길이 경계·trim), `SC-USER-CONCURRENCY-01`, `SC-ENROLL-CONCURRENCY-XX`, `SC-ENROLL-IDEMPOTENT-XX`, `SC-ENROLL-DEDUP-01`, `SC-COURSE-LIST-TIEBREAKER-XX`, `SC-COMMON-XX` |
| 설계가 간결하고 효율적인가 | [concurrency.md](./concurrency.md), [architecture.md](./architecture.md)의 결정 3단 기술 |
| API 스펙이 명확한가 | [api-spec.md](./api-spec.md) + 본 시나리오 ID 역참조 |
| 테스트 코드가 작성되어 있는가 | 본 §13.2 매핑 표 (시나리오 ↔ 테스트 메서드 1:1) |

---

## 15. 테스트 실행 가이드

### 15.1 전체 테스트 실행

```bash
./gradlew test
```

- 단위·슬라이스·통합·동시성 테스트 모두 실행.
- H2 인메모리 DB 자동 기동.
- 결과: `build/reports/tests/test/index.html`.

### 15.2 레이어별 실행

테스트 클래스명 컨벤션을 활용한 필터링.

```bash
# 단위 테스트만 (Spring 컨텍스트 미로딩 → 빠름)
./gradlew test --tests "*Test" --tests "!*IntegrationTest" --tests "!*ConcurrencyTest"

# 동시성 테스트만 (느림, CI에서 별도 잡으로 실행 권장)
./gradlew test --tests "*ConcurrencyTest"

# 멱등성 테스트만
./gradlew test --tests "*IdempotencyTest"
```

### 15.3 특정 시나리오 실행

`@DisplayName`에 시나리오 ID가 포함되어 있으므로 IDE에서 ID로 검색 가능.
빌드 도구로 단일 메서드 실행:

```bash
./gradlew test --tests "EnrollmentConcurrencyTest.enroll_정원_10_동시_100건"
```

### 15.4 동시성 테스트 주의사항

- 동시성 테스트는 **트랜잭션 격리(`@Transactional`)를 사용하지 않는다** — 실제 커밋 발생을 검증해야 함.
- 각 테스트 후 `@AfterEach`에서 명시적으로 `enrollments`, `idempotency_keys`, `courses` 카운터를 초기화한다.
- `Thread.sleep` 대신 `CountDownLatch`로 동시 출발을 보장한다 (Part 1 §3.4 패턴).

### 15.5 정합성 검증 자동 실행

`SC-ENROLL-INTEGRITY-01`은 다른 동시성/멱등성 테스트가 끝난 후 **마지막 검증 테스트**로 실행되도록 `@TestMethodOrder(OrderAnnotation.class)`로 순서를 강제한다.

### 15.6 평가자용 빠른 검증 시퀀스

평가 시점에 다음 순서로 실행하면 핵심 품질 기준을 빠르게 확인할 수 있다.

```bash
# 1. 빌드 + 전체 단위/슬라이스 테스트
./gradlew clean test --tests "*Test" --tests "!*ConcurrencyTest" --tests "!*IdempotencyTest"

# 2. 동시성·멱등성 핵심 시나리오
./gradlew test --tests "*ConcurrencyTest" --tests "*IdempotencyTest" --tests "*IntegrityTest"

# 3. 결과 리포트 확인
open build/reports/tests/test/index.html
```

전체 실행 절차는 [run.md](./run.md) 참조.
