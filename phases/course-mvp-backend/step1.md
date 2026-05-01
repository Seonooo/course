# Step 1 — User 도메인: 회원 가입 API

## 의존 컨텍스트
- `docs/erd.md` §2.1 users 테이블
- `docs/api-spec.md` §4.1 POST /api/users
- `docs/testing.md` §9 User Feature 시나리오 (`SC-USER-01~07`, `SC-USER-CONCURRENCY-01`)
- `docs/rules/coding.md` §3 클래스 정책, §6 예외 계층, §10 Optional, §13 JPA
- `docs/concurrency.md` §R3 (이메일 유니크는 step3에서 동시성 시나리오 검증)

## 작업

### 도메인 (`com.example.course.user.domain`)
- `UserType` enum: `STUDENT`, `INSTRUCTOR`
- `User` Entity
  - 필드: `id (Long, PK)`, `name`, `email (unique)`, `phone`, `passwordHash`, `userType`, `createdAt (Instant)`
  - `@Entity`, `@Getter`, `@NoArgsConstructor(access=PROTECTED)`, `@Builder` private 생성자
  - `@Column(name="email", unique=true, nullable=false)` 등 명시
  - 도메인 메서드: 정적 팩토리 `User.create(name, email, phone, passwordHash, userType)`
- `PasswordPolicy` (값 객체 또는 정적 유틸)
  - `validate(String rawPassword)`: 6~10자 + 영소/영대/숫자 중 2종 이상 — 위반 시 `PasswordPolicyViolationException`

### Repository (`com.example.course.user.repository`)
- `UserRepository extends JpaRepository<User, Long>`
  - `Optional<User> findByEmail(String email)`
  - `boolean existsByEmail(String email)`

### DTO (`com.example.course.user.dto`)
- `SignUpRequest` (Record)
  - 필드 + Bean Validation: `@NotBlank`, `@Size(max=50)`, `@Email`, `@Pattern(휴대폰)`, `@NotNull` (UserType)
- `UserResponse` (Record): `id, name, email, userType, createdAt` — **password, phone 제외**

### Service (`com.example.course.user.service`)
- `UserService.signUp(SignUpRequest): UserResponse`
  - `@Transactional`
  - 흐름: PasswordPolicy 검증 → 이메일 중복 검증(`existsByEmail`) → BCrypt 해시 → User 생성·저장 → UserResponse 변환

### Controller (`com.example.course.user.controller`)
- `UserController` `@RestController`, `@RequestMapping("/api/users")`
- `POST /api/users` → `signUp(@Valid @RequestBody SignUpRequest)`
- 성공: 201 Created + `UserResponse`

### 예외 (`com.example.course.common.exception`)
- `DomainException extends RuntimeException` (추상) — `code()`, `httpStatus()` 추상 메서드
- `DuplicateEmailException` (409, `DUPLICATE_EMAIL`)
- `PasswordPolicyViolationException` (422, `PASSWORD_POLICY_VIOLATION`)
- `ErrorResponse` (Record) — 공통 응답 형식 `{code, message, details}` ([api-spec.md §2.2](../../docs/api-spec.md))
- **`GlobalExceptionHandler` (`@RestControllerAdvice`) — minimal 매핑**:
  - `DomainException` → `httpStatus()` + `ErrorResponse(code, message, null)`
  - `MethodArgumentNotValidException` → 400 `INVALID_REQUEST` + `details.violations[{field, reason}]`
  - step3에서 `UnauthorizedException`, `ForbiddenException`, `INVALID_PAGE_PARAMETER`, JSON 파싱 에러, 기타 도메인 예외 매핑을 확장한다.

### Config (`com.example.course.common.config`)
- `PasswordEncoderConfig` — `BCryptPasswordEncoder` Bean

### 테스트
[testing.md §13.2 User Domain 매핑](../../docs/testing.md) 표를 따라 다음 테스트 클래스 작성:

- `PasswordPolicyTest` (단위, Parameterized) — `SC-USER-03`, `SC-USER-07`
- `UserSignUpControllerTest` (`@WebMvcTest`) — `SC-USER-02`, `SC-USER-03`
- `UserSignUpIntegrationTest` (`@SpringBootTest`) — `SC-USER-01`, `SC-USER-04`, `SC-USER-04-CASE`, `SC-USER-05`
- `PasswordHashingTest` (`@SpringBootTest`) — `SC-USER-06`
- **`UserSignUpConcurrencyTest` (`@SpringBootTest`) — `SC-USER-CONCURRENCY-01`** (도메인 응집을 위해 본 step에서 검증)
  - `CountDownLatch` + `ExecutorService(32)` 패턴 ([testing.md §3.4](../../docs/testing.md))
  - 동일 이메일로 N개 동시 가입 → 정확히 1건만 201, 나머지 409 `DUPLICATE_EMAIL`
  - DB 검증: `users` 테이블의 해당 이메일 레코드 정확히 1개

## AC

```bash
./gradlew build
./gradlew test --tests "*User*" --tests "*Password*"
```

시나리오 통과 (DisplayName 또는 메서드명에 ID 포함):
- `SC-USER-01` 수강생 정상 가입
- `SC-USER-02` 입력 검증 실패 (Outline)
- `SC-USER-03` 비밀번호 정책 위반 (Outline)
- `SC-USER-04` 이메일 중복
- `SC-USER-04-CASE` 이메일 대소문자 정책
- `SC-USER-05` 강사 정상 가입
- `SC-USER-06` 비밀번호 해시 저장
- `SC-USER-07` 비밀번호 2종 조합 통과 (Outline)
- **`SC-USER-CONCURRENCY-01` 동일 이메일 동시 가입 → 1건만 성공**

## 검증 절차
1. `./gradlew build` — Spotless + 단위/슬라이스/통합 테스트 모두 통과
2. (선택) `./gradlew bootRun` 후:
   ```bash
   curl -X POST http://localhost:8080/api/users \
     -H "Content-Type: application/json" \
     -d '{"name":"홍길동","email":"hong@example.com","phone":"010-1234-5678","password":"Pass12","userType":"STUDENT"}'
   ```
   → 201 + `UserResponse`
