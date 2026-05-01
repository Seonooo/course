# Step 1 — Auth 인증 응답 (X-User-Id `details.reason` 힌트)

> 결정 ② 모든 인증 실패 401 통일 + `details.reason` 분기 (`MISSING` / `INVALID_FORMAT` / `USER_NOT_FOUND`).

## 의존 컨텍스트
- `docs/api-spec.md` §2.1 인증 실패 케이스 표 (`MISSING`, `INVALID_FORMAT`, `USER_NOT_FOUND`)
- `docs/testing.md` §12.3 (`SC-ENROLL-04` Outline)
- `docs/testing.md` §10.5 (`SC-COURSE-03` 확장)
- 기존 코드: `LoginUserArgumentResolver`, `UnauthorizedException`, `GlobalExceptionHandler`

## 작업

### 1. `UnauthorizedException` 확장

`com.example.course.common.exception.UnauthorizedException`:

```java
public class UnauthorizedException extends DomainException {
    public enum Reason { MISSING, INVALID_FORMAT, USER_NOT_FOUND }

    private final Reason reason;

    public UnauthorizedException(Reason reason) {
        super("UNAUTHORIZED", "인증에 실패했습니다.", HttpStatus.UNAUTHORIZED);
        this.reason = reason;
    }

    public Map<String, Object> getDetails() {
        return Map.of("reason", reason.name());
    }
}
```

> `DomainException` 베이스에 `getDetails()` 메서드가 없으면 nullable 반환으로 추가 (다른 Exception은 null 반환 유지). 기존 호환성 유지.

### 2. `LoginUserArgumentResolver` 분기 강화

기존이 `header == null` 단일 분기로 `UnauthorizedException()`을 던지는 경우, 다음으로 갱신:

```java
String header = webRequest.getHeader("X-User-Id");

if (header == null) {
    throw new UnauthorizedException(Reason.MISSING);
}
if (header.isBlank()) {
    throw new UnauthorizedException(Reason.INVALID_FORMAT);
}

long userId;
try {
    userId = Long.parseLong(header.trim());
} catch (NumberFormatException e) {
    throw new UnauthorizedException(Reason.INVALID_FORMAT);
}

if (userId <= 0) {
    throw new UnauthorizedException(Reason.INVALID_FORMAT);
}

if (!userRepository.existsById(userId)) {
    throw new UnauthorizedException(Reason.USER_NOT_FOUND);
}

return userId;
```

> `userRepository.existsById`는 인증 요청마다 1회 추가 조회. MVP 규모에서 부담 없음. 운영 시 캐시 검토.
> `UserRepository` 의존성 주입은 `LoginUserArgumentResolver` 생성자에 추가.

### 3. `GlobalExceptionHandler` 응답 정합

`DomainException` 핸들러가 `getDetails()`를 응답 `details` 필드에 포함하도록:

```java
@ExceptionHandler(DomainException.class)
public ResponseEntity<ErrorResponse> handleDomain(DomainException e) {
    return ResponseEntity.status(e.httpStatus())
        .body(new ErrorResponse(e.code(), e.getMessage(), e.getDetails()));
}
```

`ErrorResponse`가 `details` 필드를 이미 보유 중인지 확인. 없으면 추가 (nullable, JsonInclude(NON_NULL)).

### 4. 테스트 추가/갱신

#### `LoginUserArgumentResolverTest` (`@WebMvcTest` 스타일)
- `MISSING`: 헤더 누락 → 401 + `details.reason: MISSING`
- `INVALID_FORMAT`: `"abc"`, `"-1"`, `"0"`, `""` → 401 + `details.reason: INVALID_FORMAT`
- `USER_NOT_FOUND`: `"999999"` (DB에 없는 ID) → 401 + `details.reason: USER_NOT_FOUND`

#### `EnrollmentControllerTest` (`@WebMvcTest`)
- 기존 `SC-ENROLL-04` 단일 시나리오를 Parameterized로 변경 (`enroll_X_User_Id_인증_실패`)
- 5개 케이스: `(omitted)`, `"abc"`, `"-1"`, `"0"`, `""`, `"999999"` → 모두 401 + 각자 reason

#### `CourseRegisterControllerTest` (`@WebMvcTest`)
- 기존 `SC-COURSE-03` 확장 — 동일 분기 검증

## AC

```bash
./gradlew build
./gradlew test --tests "*Auth*" --tests "*Exception*" --tests "*LoginUser*"
./gradlew test --tests "*Enrollment*" --tests "!*Concurrency*" --tests "!*Idempotency*"
./gradlew test --tests "*Course*"
./gradlew test  # 전체 회귀
```

시나리오 통과:
- `SC-ENROLL-04` Outline (5케이스)
- `SC-COURSE-03` 확장

회귀: `course-mvp-backend` + `decision-followup/step0` 모두 통과.

## 검증 절차

1. `./gradlew build`
2. `./gradlew test`
3. (선택) cURL:
   ```bash
   curl -i -X POST http://localhost:8080/api/enrollments \
     -H "Content-Type: application/json" -d '{"courseIds":[1]}'
   # → 401, details.reason: MISSING

   curl -i -X POST http://localhost:8080/api/enrollments \
     -H "X-User-Id: abc" -H "Content-Type: application/json" -d '{"courseIds":[1]}'
   # → 401, details.reason: INVALID_FORMAT

   curl -i -X POST http://localhost:8080/api/enrollments \
     -H "X-User-Id: 999999" -H "Content-Type: application/json" -d '{"courseIds":[1]}'
   # → 401, details.reason: USER_NOT_FOUND
   ```
