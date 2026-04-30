# Step 4 — Enrollment 단일 신청: 조건부 UPDATE 정원 보장

## 의존 컨텍스트
- `docs/erd.md` §2.3 enrollments, §3 핵심 제약 (UNIQUE)
- `docs/api-spec.md` §4.4 POST /api/enrollments
- `docs/concurrency.md` §2 정원 초과 방어 (조건부 UPDATE), §4 중복 방어 (UNIQUE), §5 트랜잭션 경계
- `docs/testing.md` §12.2 일반 시나리오 (단일 케이스 부분)
- `docs/rules/coding.md` §3.1 Entity 정책, §9.1 Sealed Types, §13.1~13.4 JPA

> 본 step은 신청 도메인 인프라(Entity·Repository·내부 단일 처리 로직 + API)를 모두 구축한다. step5에서 다중 신청 시나리오·부분 성공/실패 응답을 정밀화한다.

## 작업

### 도메인 (`com.example.course.enrollment.domain`)
- `Enrollment` Entity
  - 필드: `id`, `user (ManyToOne LAZY → User)`, `course (ManyToOne LAZY → Course)`, `enrolledAt (Instant)`
  - `@Entity`, `@Getter`, `@NoArgsConstructor(PROTECTED)`, `@Builder` private 생성자
  - `@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "course_id"}))`
  - 정적 팩토리: `Enrollment.create(user, course)`
- **`EnrollmentResult`** (sealed interface, [coding.md §9.1](../../docs/rules/coding.md))
  ```java
  public sealed interface EnrollmentResult
      permits EnrollmentResult.Success, EnrollmentResult.Failure {
      record Success(Long courseId, Long enrollmentId, Instant enrolledAt) implements EnrollmentResult {}
      record Failure(Long courseId, String errorCode, String message) implements EnrollmentResult {}
  }
  ```

### Repository (`com.example.course.enrollment.repository`)
- `EnrollmentRepository extends JpaRepository<Enrollment, Long>`
  - `boolean existsByUserIdAndCourseId(Long, Long)` (선택적)

### Repository 추가 (CourseRepository)
- **조건부 UPDATE 쿼리** (`com.example.course.course.repository.CourseRepository`)
  ```java
  @Modifying
  @Query("""
      UPDATE Course c
         SET c.enrollmentCount = c.enrollmentCount + 1
       WHERE c.id = :courseId
         AND c.enrollmentCount < c.maxCapacity
      """)
  int increaseEnrollmentCount(@Param("courseId") Long courseId);
  ```
  → 영향 행 수 0이면 정원 초과, 1이면 성공.

### 단일 신청 실행기 (`com.example.course.enrollment.service`)
- **`SingleEnrollmentExecutor`** (별도 컴포넌트 — Spring 프록시 self-call 회피용)
  - `enrollOne(Long userId, Long courseId): EnrollmentResult`
  - `@Transactional(propagation = Propagation.REQUIRES_NEW)` 메서드
  - 흐름:
    1. `courseRepository.findById(courseId)` — 없으면 `Failure(COURSE_NOT_FOUND)` 반환
    2. **`enrollmentRepository.existsByUserIdAndCourseId(userId, courseId)` 사전 검증** — 있으면 `Failure(DUPLICATE_ENROLLMENT)` 반환 (race window 좁힘)
    3. `userRepository.getReferenceById(userId)` (프록시; ID만 필요)
    4. `courseRepository.increaseEnrollmentCount(courseId)` — 영향 0이면 `Failure(COURSE_FULL)` 반환
    5. `Enrollment.create(user, course)` → `enrollmentRepository.save(...)`
    6. 성공 시 `Success(courseId, id, enrolledAt)` 반환
  - **트랜잭션 롤백 정책**: 실패는 결과 객체로 반환 + 트랜잭션 정상 커밋 (조건부 UPDATE 카운터는 단계 4에서 0이면 카운터 미증가). 단계 5에서 race로 인한 `DataIntegrityViolationException` 발생 시 **throw 허용** — REQUIRES_NEW 트랜잭션 자동 롤백(카운터 +1도 함께 롤백)되며, 외부 `EnrollmentService` 루프에서 catch하여 `Failure(DUPLICATE_ENROLLMENT)` 누적 (Spring `@Transactional` rollback-only 메커니즘 회피)

### Service (`com.example.course.enrollment.service`)
- `EnrollmentService.enroll(Long userId, List<Long> courseIds): MultiEnrollmentResponse`
  - `@Transactional` 사용 **금지** — REQUIRES_NEW의 부모 트랜잭션을 만들지 않는다
  - courseIds를 순차 순회하며 `executor.enrollOne(userId, id)` 호출
  - **try-catch `DataIntegrityViolationException`** → `Failure(DUPLICATE_ENROLLMENT)` 누적 (race로 인한 UNIQUE 위반 처리)
  - 결과 누적 후 `MultiEnrollmentResponse` 조립
  - **결과 순서는 요청 courseIds 순서를 유지**

### DTO (`com.example.course.enrollment.dto`)
- `EnrollmentRequest` (Record): `@NotEmpty @Size(max = 50) List<Long> courseIds`
- `EnrollmentItemResponse` (Record): `courseId`, `status (SUCCESS|FAILED)`, `enrollmentId? (nullable)`, `enrolledAt? (nullable)`, `errorCode? (nullable)`, `message? (nullable)`
- `EnrollmentSummary` (Record): `total`, `succeeded`, `failed`
- `MultiEnrollmentResponse` (Record): `results: List<EnrollmentItemResponse>`, `summary: EnrollmentSummary`
  - 정적 팩토리: `MultiEnrollmentResponse.from(List<Long> requestedIds, List<EnrollmentResult> results)`

### Controller (`com.example.course.enrollment.controller`)
- `EnrollmentController` `@RestController @RequestMapping("/api/enrollments")`
- `POST /api/enrollments` — `@LoginUser Long userId, @Valid @RequestBody EnrollmentRequest request`
- 응답: `200 OK` + `MultiEnrollmentResponse`
- (멱등성 키 처리는 step6에서 추가)

### 예외
- `CourseFullException`은 본 경로에서 throw하지 않음 (Failure 결과로 반환). Global handler 매핑은 유지.
- `DuplicateEnrollmentException` 동일.
- `CourseNotFoundException` 동일.

### 테스트
- `EnrollmentRepositoryTest` (`@DataJpaTest`)
  - `(user_id, course_id)` UNIQUE 제약 동작 검증
- `CourseRepositoryConditionalUpdateTest` (`@DataJpaTest`)
  - `increaseEnrollmentCount` 영향 행 수 = 1 (정원 여유) / 0 (정원 초과)
- `SingleEnrollmentExecutorTest` (`@SpringBootTest`)
  - 정원 여유 → Success, 카운터 +1, enrollments 1건
  - 정원 가득 → Failure(COURSE_FULL), 카운터 변화 0
  - 중복 신청 → Failure(DUPLICATE_ENROLLMENT)
  - 강의 없음 → Failure(COURSE_NOT_FOUND)
- `EnrollmentControllerTest` (`@WebMvcTest`)
  - 입력 검증 (`SC-ENROLL-03` 일부 — 빈 배열, 누락)
  - 인증 누락 (`SC-ENROLL-04`)
- `EnrollmentSingleCaseIntegrationTest` (`@SpringBootTest`)
  - 단일 강의 정상 신청 (variant of `SC-ENROLL-01`)
  - 단일 정원 초과 (variant of `SC-ENROLL-02`)
  - 단일 강의 존재 안 함 (variant of `SC-ENROLL-05`)
  - 강사도 신청 가능 (`SC-ENROLL-06`)
  - 자기 강의 신청 (`SC-ENROLL-07`)

## AC

```bash
./gradlew build
./gradlew test --tests "*Enrollment*" --tests "*ConditionalUpdate*" \
  --tests "!*Concurrency*" --tests "!*Idempotency*" --tests "!*Partial*"
```

다음 시나리오 통과 (단일 케이스 검증):
- `SC-ENROLL-03` (입력 검증), `SC-ENROLL-04` (인증)
- `SC-ENROLL-06`, `SC-ENROLL-07` (강사 신청)
- `SC-ENROLL-01`, `SC-ENROLL-02`, `SC-ENROLL-05` (단일 케이스)

기존 step1~step3 시나리오 회귀 통과.

## 검증 절차
1. `./gradlew build`
2. `./gradlew test --tests "*Enrollment*" ...`
3. (선택) bootRun 후:
   ```bash
   curl -X POST http://localhost:8080/api/enrollments \
     -H "Content-Type: application/json" -H "X-User-Id: 2" \
     -d '{"courseIds":[1]}'
   ```
   → 200 + `results: [{courseId:1, status:"SUCCESS", ...}]`
