# Step 0 — Common DTO 정규화 (trim·lowercase·길이 검증)

> 결정 ① 이메일 정규화(B), ⑧ 길이 경계 + trim(B-1) 반영.

## 의존 컨텍스트
- `docs/api-spec.md` §4.1 회원 가입 — 입력 정규화 정책 (`name`/`phone` trim, `email` trim+lowercase, `password` 정규화 없음)
- `docs/api-spec.md` §4.2 강의 등록 — `title` trim 후 길이 검증
- `docs/testing.md` §9.6 (`SC-USER-02`) — 길이 경계·trim 후 빈 문자열 Examples
- `docs/testing.md` §9.7 (`SC-USER-04-CASE`) — 정규화 후 동일 이메일 인식
- `docs/testing.md` §10.6 (`SC-COURSE-02`) — `title` 길이·trim Examples
- `docs/rules/coding.md` §4 DTO 작성 룰 (record 권장, validation 어노테이션)

## 작업

### 1. `SignUpRequest` 정규화 (DTO 컴팩트 생성자)

`com.example.course.user.dto.SignUpRequest`:

- `@Size(max = 255)` → `@Size(max = 254)` (RFC 5321 합산 한도)
- 컴팩트 생성자 추가: `name`/`phone` trim, `email` trim + lowercase, `password` 정규화 없음

```java
public record SignUpRequest(
    @NotBlank @Size(max = 50) String name,
    @NotBlank @Email @Size(max = 254) String email,
    @NotBlank @Pattern(regexp = "^01[016-9]-?\\d{3,4}-?\\d{4}$", message = "휴대폰 번호 형식이 올바르지 않습니다.")
        String phone,
    @NotBlank String password,
    @NotNull UserType userType) {

  public SignUpRequest {
    name = name == null ? null : name.trim();
    email = email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    phone = phone == null ? null : phone.trim();
    // password: 정규화 없음 (OWASP 권고)
  }
}
```

- **검증 순서**: 컴팩트 생성자 → Bean Validation. 정규화된 값에 `@Size`/`@Email`/`@Pattern` 적용.
- **trim 후 빈 문자열**: `@NotBlank`가 자동 거부 (별도 분기 불필요).

### 2. `CreateCourseRequest` 정규화

`com.example.course.course.dto.CreateCourseRequest`:

```java
public record CreateCourseRequest(
    @NotBlank @Size(max = 100) String title,
    @NotNull @Positive Integer maxCapacity,
    @NotNull @PositiveOrZero Integer price) {

  public CreateCourseRequest {
    title = title == null ? null : title.trim();
  }
}
```

### 3. 이메일 정규화의 영향 — 흐름 정합

`UserService`/`UserRepository`가 입력 이메일로 직접 중복 검증·저장하는 경우, **DTO 단에서 이미 정규화되어 있으므로 추가 작업 없음**. 검증/조회/저장이 모두 동일 정규화 값으로 일관됨.

> 향후 다른 진입점(예: 로그인 미구현 영역)에서 이메일을 받는 경로가 추가되면 동일 정규화 적용. 일단 본 step에서는 SignUpRequest 단에서만 처리.

### 4. 테스트 추가/갱신

#### `UserSignUpControllerTest` (`@WebMvcTest`)
- 기존 `SC-USER-02` Parameterized 케이스 확장:
  - `name 51자 초과` → 400
  - `name "   "` (trim 후 빈 문자열) → 400 (`@NotBlank`)
  - `email 255자 초과` → 400 (정규화 후 길이도 254 초과)

#### `UserSignUpIntegrationTest` (`@SpringBootTest`)
- 기존 `SC-USER-04-CASE` 메서드 변경:
  - 메서드명: `signUp_이메일_정규화_후_중복_409`
  - 1차: `hong@example.com` 정상 가입
  - 2차: `email = "  Hong@Example.com  "`로 시도 → 409 `DUPLICATE_EMAIL`
  - 단일 동일 이메일 중복(`SC-USER-04`)과는 분리 메서드 유지

#### `CourseRegisterControllerTest` (`@WebMvcTest`)
- 기존 `SC-COURSE-02` Parameterized 케이스 확장:
  - `title "a" * 101` → 400
  - `title "   "` → 400 (`@NotBlank`)

## AC

```bash
./gradlew build
./gradlew test --tests "*User*"
./gradlew test --tests "*Course*"
./gradlew test  # 전체 회귀
```

시나리오 통과:
- `SC-USER-02` 확장 Examples (길이·trim)
- `SC-USER-04-CASE` (정규화 후 409)
- `SC-COURSE-02` 확장 Examples (101자·trim 후 빈 문자열)

회귀: `course-mvp-backend` 모든 시나리오 통과.

## 검증 절차

1. `./gradlew build`
2. `./gradlew test`
3. (선택) bootRun 후 cURL:
   ```bash
   # 1차 정상 가입
   curl -X POST http://localhost:8080/api/users \
     -H "Content-Type: application/json" \
     -d '{"name":"홍길동","email":"hong@example.com","phone":"010-1234-5678","password":"Pass12","userType":"STUDENT"}'
   # → 201

   # 2차: 정규화 후 동일 → 409
   curl -X POST http://localhost:8080/api/users \
     -H "Content-Type: application/json" \
     -d '{"name":"홍길동","email":"  Hong@Example.com  ","phone":"010-1234-5679","password":"Pass12","userType":"STUDENT"}'
   # → 409 DUPLICATE_EMAIL

   # title trim 후 빈 문자열
   curl -X POST http://localhost:8080/api/courses \
     -H "X-User-Id: 1" -H "Content-Type: application/json" \
     -d '{"title":"   ","maxCapacity":10,"price":50000}'
   # → 400 INVALID_REQUEST
   ```
