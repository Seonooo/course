# Step 3 — Enrollment 요청 검증 (courseIds 중복 허용·@Positive·byte-equal 시나리오)

> 결정 ④ courseIds 중복 허용(D), ⑦ 0/음수/null 거부(D), ⑤ byte-equal 시나리오 추가.

## 의존 컨텍스트
- `docs/api-spec.md` §4.4 — `courseIds` 표 (양의 정수, 중복 허용, 강의별 결과 반환)
- `docs/api-spec.md` §2.3 — 멱등키 byte-equal 비교
- `docs/testing.md` §12.3 (`SC-ENROLL-03` 확장 — 0/음수/null 행)
- `docs/testing.md` §12.5 (`SC-ENROLL-DEDUP-01` 신설)
- `docs/testing.md` §12.7 (`SC-ENROLL-IDEMPOTENT-02` Outline — 순서 다름)
- 기존 코드: `EnrollmentRequest` (현재 LinkedHashSet으로 dedup 처리), `EnrollmentService`

## 작업

### 1. `EnrollmentRequest` — dedup 제거 + `@Positive` 추가

`com.example.course.enrollment.dto.EnrollmentRequest`:

```java
public record EnrollmentRequest(
    @NotEmpty @Size(max = 50) List<@NotNull @Positive Long> courseIds) {
  // 기존의 LinkedHashSet dedup 제거 — 중복 허용 (강의별 결과 반환)
}
```

- `@Positive` 추가: 0/음수 거부 (JSR-303 형식 검증 단계)
- `@NotNull`: courseIds 배열 내 null 거부 (이미 있음, 유지)
- 컴팩트 생성자에서 dedup 제거

### 2. `EnrollmentService` 영향 검토

기존 `EnrollmentService.enroll()`은 `request.courseIds()`를 그대로 루프 돌며 `SingleEnrollmentExecutor`로 위임하는 구조. dedup 제거 후 동작:

- 첫 100 → 정상 INSERT, `enrollment_count` +1, `SUCCESS`
- 두 번째 100 → 사전 `existsBy` 검증 또는 INSERT 시 `DataIntegrityViolation` → `DUPLICATE_ENROLLMENT`
- 결과 배열 length는 입력과 동일 (입력↔응답 1:1 보존)

> 기존 `SingleEnrollmentExecutor`가 사전 `existsBy` 검증 + race throw 패턴이라 dedup 제거 후에도 자연스럽게 동작.
> 다만 **summary 계산** (`succeeded`/`failed`/`total`)이 results 길이 기반인지 확인. 길이 기반이면 자연 정합.

### 3. 테스트 추가/갱신

#### `EnrollmentControllerTest` (`@WebMvcTest`)
- 기존 `SC-ENROLL-03` Parameterized 케이스 확장:
  - `[100, 0]` → 400 (`@Positive` 위반)
  - `[100, -1]` → 400
  - `[100, null]` → 400 (`@NotNull`)
- `details.violations`에 `field "courseIds[N]"` 형식으로 위반 위치 포함 검증.

#### `EnrollmentIntegrationTest` (`@SpringBootTest`)
- 신설 `enroll_단일_요청_내_중복_courseId` (`SC-ENROLL-DEDUP-01`):
  - Given: 강의 100 정원 여유, 사용자 신청 이력 없음
  - When: `courseIds=[100, 100, 101]` 신청
  - Then: HTTP 200, results 길이 3
    - `[0]`: courseId=100, status=SUCCESS, enrollmentId 발급
    - `[1]`: courseId=100, status=FAILED, errorCode=DUPLICATE_ENROLLMENT
    - `[2]`: courseId=101, status=SUCCESS
  - And: summary `total=3, succeeded=2, failed=1`
  - And: `course_100.enrollment_count == 1` (1번만 증가)
  - And: enrollments에 `(user, 100)` 정확히 1개

#### `EnrollmentIdempotencyTest` (`@SpringBootTest`)
- 기존 `SC-ENROLL-IDEMPOTENT-02` 단일 시나리오를 Parameterized로 변경:
  - 케이스 1: 1차 `[100]` + 2차 `[101]` → 422
  - 케이스 2: 1차 `[100, 101]` + 2차 `[101, 100]` → 422 (**byte-equal** 비교, 순서만 달라도 다른 본문)
  - 케이스 3: 1차 `[100]` + 2차 `[100, 200]` → 422 (길이 다름)

## AC

```bash
./gradlew build
./gradlew test --tests "*Enrollment*" --tests "!*Concurrency*"
./gradlew test --tests "*Idempotency*"
./gradlew test  # 전체 회귀
```

시나리오 통과:
- `SC-ENROLL-03` 확장 Examples (0/음수/null)
- `SC-ENROLL-DEDUP-01` (단일 요청 중복 → 첫 건 SUCCESS, 나머지 DUPLICATE_ENROLLMENT)
- `SC-ENROLL-IDEMPOTENT-02` Outline (3 케이스, byte-equal 비교)

회귀: `course-mvp-backend` + `decision-followup/step0~2` 모두 통과.

## 검증 절차

1. `./gradlew build`
2. `./gradlew test`
3. (선택) cURL — 단일 요청 중복:
   ```bash
   curl -X POST http://localhost:8080/api/enrollments \
     -H "X-User-Id: 2" -H "Content-Type: application/json" \
     -d '{"courseIds":[1, 1, 2]}' | jq
   # → results 3개 — 첫 1=SUCCESS, 두 번째 1=DUPLICATE_ENROLLMENT, 2=SUCCESS

   # 0/음수 거부
   curl -X POST http://localhost:8080/api/enrollments \
     -H "X-User-Id: 2" -H "Content-Type: application/json" \
     -d '{"courseIds":[1, 0]}' | jq
   # → 400 INVALID_REQUEST
   ```
