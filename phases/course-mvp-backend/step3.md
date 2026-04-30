# Step 3 — 인증 인터셉터 + 글로벌 예외 핸들러

## 의존 컨텍스트
- `docs/architecture.md` §5 인증, §6 횡단 관심사 (예외 처리, 입력 검증)
- `docs/api-spec.md` §2.1 X-User-Id, §2.2 응답 포맷, §2.5 검증 실패 응답, §3 에러 코드 카탈로그
- `docs/rules/coding.md` §6 예외 계층, §9.3 Pattern matching with instanceof
- `docs/testing.md` (인증/예외 관련 시나리오)

## 작업

### 인증 (`com.example.course.common.auth`)
- `@LoginUser` 어노테이션 (메서드 파라미터용)
- `LoginUserArgumentResolver implements HandlerArgumentResolver`
  - `X-User-Id` 헤더 추출 → Long 변환
  - `UserRepository`로 회원 존재 확인
  - 누락/존재 안 함 → `UnauthorizedException`
  - 정상 → `User` 또는 `Long userId` 주입
- `WebConfig` (`WebMvcConfigurer`) — ArgumentResolver 등록

### 예외 응답 (`com.example.course.common.exception`)
- `ErrorResponse` (Record): `code`, `message`, `details: Object` (nullable)
- `GlobalExceptionHandler` (`@RestControllerAdvice`)
  - **Pattern matching with instanceof** ([coding.md §9.3](../../docs/rules/coding.md))로 도메인 예외 매핑
  - 처리 대상:
    - `DomainException` → 자체 `httpStatus()` + `code()` 사용
    - `MethodArgumentNotValidException` (Bean Validation) → 400 `INVALID_REQUEST` + `details.violations[]`
    - `MethodArgumentTypeMismatchException` → 400 `INVALID_REQUEST` 또는 `INVALID_PAGE_PARAMETER` (path/query 변환 실패)
    - `DataIntegrityViolationException` → step5/step6에서 정밀화 (지금은 500 또는 409로 임시)
    - 기타 `Exception` → 500 `INTERNAL_ERROR`
  - 모든 응답은 `ErrorResponse` 형식

> 인증 누락(`UNAUTHORIZED`)은 **`LoginUserArgumentResolver`가 단일 출처**로 `UnauthorizedException`을 던지며, 해당 예외는 위 `DomainException` 분기에서 처리된다. `MissingRequestHeaderException`은 본 시스템에서 발생 경로가 없으므로 별도 매핑 불필요.

### 권한 정책 (`com.example.course.common.auth`)
- `InstructorOnly` 정책 — Course 등록에 사용 (이미 step2에서 ForbiddenException 사용 중)
  - 정책 객체 또는 단순 service 내부 if 분기 (선택)
- `UserType.canCreateCourse()` 같은 도메인 메서드 추가 검토

### 추가 예외 (필요 시)
- `UnauthorizedException` (401, `UNAUTHORIZED`)
- 이미 만든 `ForbiddenException`, `InvalidPageParameterException`이 GlobalHandler에서 정상 매핑되는지 확인

### 컨트롤러 변경
- `UserController.signUp` — 그대로 (비로그인)
- `CourseController.createCourse` — `@RequestHeader("X-User-Id")` → `@LoginUser` 또는 ArgumentResolver로 통일

### 테스트
- `LoginUserArgumentResolverTest` (`@WebMvcTest` 또는 단위) — 헤더 누락/존재 안 함/정상
- `GlobalExceptionHandlerTest` — 각 예외 타입의 응답 코드/포맷 검증
- 기존 step1, step2 시나리오 모두 여전히 통과해야 함
- 추가 검증 시나리오 (api-spec.md 케이스 표 기반):
  - `X-User-Id` 누락 → 401 `UNAUTHORIZED`
  - 수강생이 강의 등록 → 403 `FORBIDDEN`
  - Bean Validation 실패 응답 형식 (`details.violations[]`)

## AC

```bash
./gradlew build
./gradlew test
```

다음 시나리오 통과:
- `SC-COURSE-03` (X-User-Id 누락 → 401)
- `SC-COURSE-04` (수강생 권한 거부 → 403)
- `SC-USER-02` 모든 케이스 (검증 실패 응답 포맷)
- `SC-COURSE-LIST-03` 모든 케이스 (페이지 파라미터 오류 → 400)

기존 step1·step2의 모든 시나리오 회귀 통과.

## 검증 절차
1. `./gradlew build`
2. `./gradlew test`
3. (선택) bootRun 후 권한 거부 케이스 수동 검증:
   ```bash
   # 수강생(id=2)이 강의 등록 시도 → 403
   curl -X POST http://localhost:8080/api/courses \
     -H "Content-Type: application/json" -H "X-User-Id: 2" \
     -d '{"title":"x","maxCapacity":10,"price":0}' -w "\n%{http_code}\n"
   ```
