# 코딩 컨벤션

> 본 프로젝트의 Java/Spring 코드 작성 규칙.

---

## 1. 패키지 구조

[architecture.md §3](../architecture.md)의 도메인 단위 구조를 따른다.

```
com.example.course
├── user / course / enrollment      # 도메인별 패키지
│   ├── controller
│   ├── service
│   ├── domain                      # Entity, 값 객체, 도메인 서비스
│   ├── dto                         # Record DTO 모음
│   └── repository
├── common                          # 횡단 관심사
│   ├── auth
│   ├── exception
│   ├── idempotency
│   └── config
└── CourseApplication.java
```

---

## 2. 네이밍 컨벤션

| 대상 | 규칙 | 예시 |
|------|------|------|
| 클래스 | UpperCamelCase | `EnrollmentService` |
| 메서드 | lowerCamelCase, 동사로 시작 | `createCourse`, `findByEmail` |
| 변수 | lowerCamelCase | `enrollmentCount` |
| 상수 | UPPER_SNAKE_CASE | `MAX_PAGE_SIZE` |
| 패키지 | 소문자, 단수형 | `enrollment` (not `enrollments`) |

### 레이어별 클래스 접미

| 접미 | 용도 |
|------|------|
| `XxxController` | REST 컨트롤러 |
| `XxxService` | 유스케이스 서비스 |
| `XxxRepository` | JPA 리포지토리 |
| `XxxRequest` | 요청 DTO (Record) |
| `XxxResponse` | 응답 DTO (Record) |
| `XxxException` | 도메인 예외 |

### 테스트 메서드 네이밍

[testing.md §13.1](../testing.md)의 시나리오 ID + 한국어 설명 형식.

```java
@DisplayName("[SC-ENROLL-CONCURRENCY-01] 정원 10명 강의에 동시 100건 신청 시 정확히 10건만 성공")
void enroll_정원_10_동시_100건() { ... }
```

---

## 3. 클래스 종류별 정책

### 3.1 JPA Entity — 일반 클래스 + Lombok 보조

```java
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Course {
    @Id @GeneratedValue
    private Long id;

    private String title;
    private int maxCapacity;
    private int enrollmentCount;

    @Builder
    private Course(String title, int maxCapacity) {
        this.title = title;
        this.maxCapacity = maxCapacity;
        this.enrollmentCount = 0;
    }

    // 도메인 메서드: changeTitle, increaseEnrollmentCount 등
}
```

**필수 어노테이션**:
- `@Getter`
- `@NoArgsConstructor(access = AccessLevel.PROTECTED)` — JPA 프록시용, 외부 호출 차단
- `@Builder` — private 생성자에 결합

**금지 어노테이션**:
- `@Data` — 양방향 관계에서 hashCode 무한 루프 위험
- `@Setter` — 무분별한 변경 방지
- `@EqualsAndHashCode` 기본값 — 모든 필드 비교는 부적절

**상태 변경**: 도메인 메서드로만 (`course.increaseEnrollmentCount()`).

### 3.2 Request / Response DTO — Record

```java
public record SignUpRequest(
    @NotBlank @Size(max = 50) String name,
    @NotBlank @Email String email,
    @NotBlank @Pattern(regexp = "^010-\\d{4}-\\d{4}$") String phone,
    @NotBlank String password,
    @NotNull UserType userType
) {}
```

**원칙**:
- Bean Validation 어노테이션은 컴포넌트에 직접
- Lombok 미사용 (Record가 자동 제공)
- Compact Constructor로 추가 검증 가능

### 3.3 값 객체 — Record

```java
public record Money(long amount, String currency) {
    public Money {
        if (amount < 0) throw new IllegalArgumentException("음수 금액 불가");
    }
}
```

### 3.4 Service / Controller — 일반 클래스 + Lombok

```java
@RestController
@RequestMapping("/api/enrollments")
@RequiredArgsConstructor
public class EnrollmentController {
    private final EnrollmentService enrollmentService;
    // ...
}
```

`@RequiredArgsConstructor` + `final` 필드로 생성자 주입.

---

## 4. Lombok 사용 룰 — 매트릭스

| 어노테이션 | Entity | DTO (Record) | Service / Controller |
|----------|--------|--------------|----------------------|
| `@Getter` | ✅ | ❌ (불필요) | 필요 시 |
| `@NoArgsConstructor(PROTECTED)` | ✅ | ❌ | ❌ |
| `@RequiredArgsConstructor` | ❌ | ❌ | ✅ |
| `@Builder` | ✅ (private 생성자에) | ❌ | 필요 시 |
| `@Data` | ❌ **금지** | ❌ | ❌ |
| `@Setter` | ❌ **금지** | ❌ | ❌ |
| `@EqualsAndHashCode` 기본값 | ❌ **금지** | ❌ | ❌ |

---

## 5. Record 사용 룰

| 영역 | 사용 |
|------|------|
| Request / Response DTO | ✅ |
| 값 객체 (Money, Email 등) | ✅ |
| Service 내부 다중 값 반환 | ✅ |
| JPA Entity | ❌ (불호환 — 가변 상태·프록시·무인자 생성자 필요) |
| 상속이 필요한 도메인 객체 | ❌ (Record는 final) |
| 점진적 빌드가 필요한 객체 | 신중 (`@Builder`가 더 적합한 경우) |

---

## 6. 예외 계층

```
DomainException (추상, RuntimeException 상속)
├── DuplicateEmailException
├── PasswordPolicyViolationException
├── CourseFullException
├── DuplicateEnrollmentException
├── CourseNotFoundException
├── UnauthorizedException
└── ForbiddenException
```

- 모든 도메인 예외는 `DomainException` 상속
- 글로벌 핸들러(`@RestControllerAdvice`)에서 타입별로 HTTP 코드 매핑
- 응답 형식·HTTP 코드는 [api-spec.md §3](../api-spec.md) 카탈로그를 단일 출처로 사용

### Global Exception Handler 작성 룰 (필수)

step8에서 발견된 함정을 룰화 — 다음 핸들러 작성·확장 시 반드시 준수.

**1. fallback `@ExceptionHandler(Exception.class)`는 반드시 stack trace 로깅**

```java
private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

@ExceptionHandler(Exception.class)
public ResponseEntity<ErrorResponse> handleUnknown(Exception e) {
    log.error("Unhandled exception in request processing", e);  // ← 필수
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
        .body(ErrorResponse.of("INTERNAL_ERROR", "서버 내부 오류가 발생했습니다."));
}
```

→ 로깅 없으면 5xx 발생 시 원인이 깜깜. 운영 디버깅 자체가 불가.

**2. Spring 표준 예외는 specific handler로 4xx 매핑** (fallback 500에 잡히지 않게)

| Spring 예외 | 매핑 | 의미 |
|------------|------|------|
| `MethodArgumentNotValidException` | 400 `INVALID_REQUEST` | Bean Validation 위반 |
| `MethodArgumentTypeMismatchException` | 400 `INVALID_REQUEST` 또는 `INVALID_PAGE_PARAMETER` | 타입 변환 실패 |
| `HttpMessageNotReadableException` | 400 `INVALID_REQUEST` | JSON 파싱 실패 (잘못된 본문, 인코딩 오류, 알 수 없는 enum 값 등) |
| `Exception` (fallback) | 500 `INTERNAL_ERROR` | 그 외 (반드시 로깅) |

→ Spring 표준 예외가 fallback에 잡히면 클라이언트가 500을 받아 운영자가 4xx인 줄 모르고 디버깅 시간을 낭비한다.

---

## 7. 포매터 — Spotless + Google Java Format

### 설정 (`build.gradle.kts`)

```kotlin
plugins {
    id("com.diffplug.spotless") version "6.x"
}

spotless {
    java {
        googleJavaFormat()
        importOrder()
        removeUnusedImports()
        endWithNewline()
    }
}

tasks.named("check") { dependsOn("spotlessCheck") }
```

### 명령

| 명령 | 용도 |
|------|------|
| `./gradlew spotlessApply` | 자동 포맷 적용 |
| `./gradlew spotlessCheck` | 포맷 위반 검출 (CI) |
| `./gradlew build` | 빌드 시 포맷 자동 검증 |

---

## 8. 기타 규칙

- import wildcard 금지 (`import a.b.*` X)
- 줄 길이: Google Java Format 기본값 (100자)
- `final` 권장: 필드, 메서드 파라미터, 지역 변수
- 한 클래스 한 파일
- 중첩 클래스: `static` 권장 (특히 Builder 패턴)
- TODO 주석은 GitHub Issue 링크 또는 시나리오 ID 포함

---

## 9. Modern Java 활용 (Java 21)

다음 기능을 적극 활용한다 — 표현력·타입 안전성 향상.

### 9.1 Sealed Types — ADT 패턴

"성공 또는 실패" 같은 닫힌 계층 구조에 사용. Pattern matching과 결합해 분기를 안전하게 표현.

```java
public sealed interface EnrollmentResult
    permits EnrollmentResult.Success, EnrollmentResult.Failure {

    record Success(Long enrollmentId, Instant enrolledAt) implements EnrollmentResult {}
    record Failure(String errorCode, String message) implements EnrollmentResult {}
}
```

### 9.2 Switch Expressions

`CourseSort` enum 기반 정렬, 에러 → HTTP 코드 매핑 등에 활용.

```java
return switch (sort) {
    case RECENT  -> Sort.by(Direction.DESC, "createdAt");
    case POPULAR -> Sort.by(Direction.DESC, "enrollmentCount");
    case RATE    -> Sort.unsorted();  // 신청률은 JPQL 표현식
};
```

### 9.3 Pattern Matching with `instanceof`

글로벌 예외 핸들러 등 다형성 분기에서 explicit cast 제거.

```java
if (e instanceof CourseFullException cfe) {
    return ErrorResponse.of(409, "COURSE_FULL", cfe.getMessage());
}
```

### 9.4 Text Blocks

테스트의 다중라인 JSON·SQL에 사용.

```java
String json = """
    {
      "name": "홍길동",
      "email": "hong@example.com"
    }
    """;
```

---

## 10. Optional 사용 정책

| 사용처 | 허용 |
|-------|------|
| 메서드 **반환 타입** (e.g. `findByEmail(): Optional<User>`) | ✅ |
| 필드 | ❌ |
| 메서드 파라미터 | ❌ |
| 컬렉션 요소 (`List<Optional<T>>`) | ❌ |

권장 사용 패턴:

```java
userRepository.findByEmail(email)
    .orElseThrow(() -> new UnauthorizedException("회원이 존재하지 않습니다"));
```

---

## 11. 클래스 멤버 순서

다음 순서로 정렬한다 — 코드 리뷰 가독성을 위해.

1. 정적 상수 (`static final`)
2. 인스턴스 필드
3. 정적 팩토리 / 생성자
4. `public` 메서드
5. `protected` 메서드
6. `private` 메서드
7. (필요 시) 중첩 타입

---

## 12. Streams · 방어적 복사

### Streams

- 연산 체인은 **3~4개 이내**. 더 복잡하면 일반 `for` 루프 사용.
- 메서드 참조 우선: `.map(Course::getTitle)` over `.map(c -> c.getTitle())`.
- 부작용 있는 람다 금지 (스트림은 transform 전용).

### 방어적 복사

- 컬렉션을 외부로 노출하는 게터는 **불변 복사본 반환**: `List.copyOf(list)`, `Map.copyOf(map)`.
- 내부 mutable 컬렉션을 그대로 반환하지 않는다.

---

## 13. JPA 사용 룰

### 13.1 Lazy Loading 기본

- 모든 `@ManyToOne`, `@OneToOne`은 **명시적으로** `FetchType.LAZY`.
- `@OneToMany`, `@ManyToMany`는 기본 LAZY 유지.
- EAGER는 도입하지 않는다 — 예측 불가능한 N+1의 주범.

### 13.2 N+1 방어 — 우선순위

목록 조회에서 연관 엔티티 정보가 필요하면 다음 순서로 적용한다.

| 우선 | 방식 | 예 |
|------|-----|-----|
| **1순위** | **DTO Projection** (Record) | JPQL `new` 생성자 — 페이지네이션 + 필요한 필드만 |
| 2순위 | **`default_batch_fetch_size`** (전역 설정) | `application.yml`에 100 — 모든 lazy load의 안전망 |
| 3순위 | `JOIN FETCH` | 단건 조회 + ToOne (페이징 없을 때만) |
| 4순위 | `@EntityGraph` | LEFT OUTER JOIN만 가능, 선언적 |

#### 우리 프로젝트의 구체 예 — `GET /api/courses`

응답에 `instructor.name`이 포함되므로 **DTO Projection 필수**:

```java
public record CourseListItem(
    Long id, String title, int price, int maxCapacity, int enrollmentCount,
    Long instructorId, String instructorName, Instant createdAt
) {}

@Query("""
    SELECT new com.example.course.course.dto.CourseListItem(
        c.id, c.title, c.price, c.maxCapacity, c.enrollmentCount,
        u.id, u.name, c.createdAt
    )
    FROM Course c JOIN c.instructor u
    """)
Page<CourseListItem> findAllListItems(Pageable pageable);
```

→ 1 쿼리로 끝. Course 엔티티를 거치지 않으므로 N+1 발생 경로 자체가 없음.

### 13.3 페이지네이션 + JOIN FETCH 금지

- `Pageable` + `JOIN FETCH` 컬렉션 조합은 **Hibernate가 메모리 페이징으로 강제 전환** — 위험.
- Hibernate는 기본적으로 **silent warning**(`HHH90003004`)만 출력하고 동작 → **`fail_on_pagination_over_collection_fetch=true` 설정으로 명시적 예외 전환** ([§13.8 베이스라인 설정](#138-hibernate-베이스라인-설정) 참조).
- 페이지네이션 필요한 조회는 **DTO Projection만** 사용.

### 13.4 읽기 전용 트랜잭션

조회 전용 메서드에는 `@Transactional(readOnly = true)` 명시.

```java
@Transactional(readOnly = true)
public Page<CourseListItem> getCourses(Pageable pageable, CourseSort sort) { ... }
```

이점: 변경 감지 비용 절약, read replica 라우팅 호환성.

### 13.5 엔티티 동등성

- `@EqualsAndHashCode` 기본값 금지 (이미 §4).
- ID 기반 자동 생성도 위험 — 영속화 전에는 ID가 `null`.
- 도메인적 동등성이 필요한 경우에만 명시적으로 작성하고, 그 외에는 객체 동일성(reference equality)에 의존.

### 13.6 CascadeType

- `CascadeType.ALL` 남용 금지.
- 부모-자식 생명주기가 명확히 함께 가는 경우에만 `PERSIST`/`MERGE` 적용.
- 우리 프로젝트의 모델은 단순하여 cascade가 거의 불필요.

### 13.7 양방향 관계

- 본 프로젝트는 **단방향 관계만** 사용 (`Course → instructor_id`, `Enrollment → user_id, course_id`).
- 양방향이 필요해 보이면 도입 전 **DTO Projection으로 해결 가능한지 먼저 검토**.

### 13.8 Hibernate 베이스라인 설정

`application.yml`에 다음 설정을 적용한다 — N+1 방어와 잘못된 페이징 패턴 조기 검출의 안전망.

```yaml
spring:
  jpa:
    properties:
      hibernate:
        default_batch_fetch_size: 100
        query:
          in_clause_parameter_padding: true
          fail_on_pagination_over_collection_fetch: true
```

| 설정 | 효과 |
|------|------|
| `default_batch_fetch_size: 100` | ToOne/ToMany lazy load 시 IN 절로 묶어 N+1 → N/100+1 수준으로 완화. DTO Projection 누락 지점의 안전망 |
| `in_clause_parameter_padding: true` | IN 절 파라미터를 2의 제곱 단위로 패딩 → DBMS Query Plan Cache 히트율 ↑ |
| **`fail_on_pagination_over_collection_fetch: true`** | JOIN FETCH + Pageable 조합 시 **silent warning이 아닌 예외**로 전환 → 인메모리 페이징을 조기 차단 |

> 본 설정은 [step0](../../phases/course-mvp-backend/step0.md)에서 `application.yml`에 적용된다.

### 13.9 MultipleBagFetchException 회피 (향후 대비)

> 본 프로젝트의 현재 모델에는 `@OneToMany`/`@ManyToMany` 컬렉션이 없어 **현재는 발생 경로 없음**. 향후 컬렉션 추가 시 본 룰을 적용한다.

- 둘 이상의 `List` 컬렉션을 한 쿼리에서 JOIN FETCH 하면 Cartesian Product가 폭발하여 `MultipleBagFetchException` 발생.
- 회피 방법:
  - **`Set`을 사용**해 `bag` 의미를 제거 (일반적 권장)
  - 컬렉션마다 **분리 쿼리** + Hibernate Persistence Context 활용
  - 또는 DTO Projection으로 우회

---

## 14. 관련 문서

- [문서화 룰](./documentation.md)
- [Git 워크플로우](./git-workflow.md)
- [리뷰 체크리스트](./review-checklist.md)
- [아키텍처](../architecture.md)
- [API 명세](../api-spec.md)
- [데이터 모델](../erd.md)
