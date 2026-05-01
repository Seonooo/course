# Step 6 — Idempotency 컴포넌트

## 의존 컨텍스트
- `docs/erd.md` §2.4 idempotency_keys 테이블
- `docs/api-spec.md` §2.3 멱등성 정책, §3.3 충돌 응답 표
- `docs/concurrency.md` §3 멱등성 정책 (R2), §3.4 처리 중 타임아웃 30초, §3.5 저장·정리 전략
- `docs/testing.md` §12.6 멱등성 시나리오 (`SC-ENROLL-IDEMPOTENT-01~06`)
- `docs/rules/coding.md` §13 JPA 사용 룰

## 작업

### 도메인 (`com.example.course.common.idempotency`)
- `IdempotencyKeyEntity` (Entity, 매핑명 `idempotency_keys`)
  - 필드: `id`, `userId`, `idempotencyKey`, `requestUrl`, `httpMethod`, `requestHash (VARCHAR 64)`,
    `status (VARCHAR 20)`, `responseStatus (Integer, nullable)`, `responseBody (VARCHAR 8000, nullable)`,
    `createdAt`, `completedAt (nullable)`
  - `@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"userId","idempotencyKey","requestUrl","httpMethod"}))`
  - `@Index(name = "idx_idem_created_at", columnList = "createdAt")` — 정리 쿼리용
- `IdempotencyStatus` enum: `IN_PROGRESS`, `COMPLETED`
- 도메인 메서드: `markCompleted(int httpStatus, String body, Instant now)`, `isStale(Instant now, Duration timeout)`

### 정책 상수 (`com.example.course.common.idempotency`)
- `IdempotencyPolicy` (정적 상수 또는 `@ConfigurationProperties`)
  - `KEY_MAX_LENGTH = 300`
  - `RESPONSE_BODY_MAX_BYTES = 8 * 1024`
  - `PROCESSING_TIMEOUT = Duration.ofSeconds(30)`
  - `TTL = Duration.ofDays(1)`

### Repository
- `IdempotencyKeyRepository extends JpaRepository<IdempotencyKeyEntity, Long>`
  - `Optional<IdempotencyKeyEntity> findByUserIdAndIdempotencyKeyAndRequestUrlAndHttpMethod(...)`
  - `@Modifying @Query("DELETE FROM IdempotencyKeyEntity i WHERE i.createdAt < :before")` `int deleteExpired(Instant before)`

### Precheck 결과 (sealed)
```java
public sealed interface IdempotencyPrecheck {
    record Proceed() implements IdempotencyPrecheck {}
    record Cached(int httpStatus, String body) implements IdempotencyPrecheck {}
    record Processing() implements IdempotencyPrecheck {}
    record Mismatch() implements IdempotencyPrecheck {}
}
```

### Service (`com.example.course.common.idempotency`)
- **`IdempotencyService`**
  - `precheck(Long userId, String key, String url, String method, String bodyHash): IdempotencyPrecheck`
    - `@Transactional(propagation = Propagation.REQUIRES_NEW)` — 본 비즈니스 트랜잭션과 분리 ([concurrency.md §5.1](../../docs/concurrency.md))
    - 흐름:
      1. 키 형식 검증 (길이 1~300) — 위반은 Controller 단에서 사전 처리 (precheck에 들어오지 않음)
      2. 기존 레코드 조회
      3. 없으면 `IN_PROGRESS` INSERT → `Proceed()`
      4. **`COMPLETED` + TTL(1일) 초과 → lazy 검증 적중 → 기존 레코드를 새 IN_PROGRESS로 갱신 → `Proceed()`** ([concurrency.md §3.5](../../docs/concurrency.md) lazy 검증 + 배치 이중 전략의 lazy 측)
      5. `COMPLETED` + TTL 이내 + bodyHash 동일 → `Cached(...)`
      6. `COMPLETED` + TTL 이내 + bodyHash 다름 → `Mismatch()`
      7. `IN_PROGRESS` + 처리 중 (created_at + 30s > now) → `Processing()`
      8. `IN_PROGRESS` + stale → 기존 레코드를 새 IN_PROGRESS로 갱신 → `Proceed()`
  - `complete(Long userId, String key, String url, String method, int httpStatus, String body)`
    - `@Transactional(propagation = Propagation.REQUIRES_NEW)`
    - **본문 8KB 초과**: 캐시 미적용 — 기존 IN_PROGRESS 레코드 삭제 (다음 동일 키 요청은 재처리)
    - 8KB 이내: `markCompleted` 호출 후 save
- **본문 해시 유틸리티**
  - `RequestHashUtil.sha256(String body): String` — 64자 hex

### Controller 통합

`EnrollmentController.enroll`을 다음과 같이 수정:

```java
@PostMapping
public ResponseEntity<MultiEnrollmentResponse> enroll(
        @LoginUser Long userId,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        @Valid @RequestBody EnrollmentRequest request) {

    if (idempotencyKey == null) {
        return ResponseEntity.ok(enrollmentService.enroll(userId, request.courseIds()));
    }

    // 키 형식 검증
    if (idempotencyKey.length() > IdempotencyPolicy.KEY_MAX_LENGTH || idempotencyKey.isBlank()) {
        throw new InvalidIdempotencyKeyException();
    }

    String bodyJson = objectMapper.writeValueAsString(request);
    String bodyHash = RequestHashUtil.sha256(bodyJson);

    IdempotencyPrecheck pre = idempotencyService.precheck(
        userId, idempotencyKey, "/api/enrollments", "POST", bodyHash);

    return switch (pre) {
        case IdempotencyPrecheck.Cached c -> deserializeAndReturn(c);
        case IdempotencyPrecheck.Processing p -> throw new IdempotentRequestProcessingException();
        case IdempotencyPrecheck.Mismatch m -> throw new IdempotentRequestMismatchException();
        case IdempotencyPrecheck.Proceed proceed -> {
            try {
                MultiEnrollmentResponse resp = enrollmentService.enroll(userId, request.courseIds());
                String respJson = objectMapper.writeValueAsString(resp);
                idempotencyService.complete(userId, idempotencyKey, "/api/enrollments", "POST", 200, respJson);
                yield ResponseEntity.ok(resp);
            } catch (Exception e) {
                // 5xx는 캐시 안 함 — IN_PROGRESS 레코드 삭제 후 예외 전파
                idempotencyService.discard(userId, idempotencyKey, "/api/enrollments", "POST");
                throw e;
            }
        }
    };
}
```

→ 위 `discard` 메서드도 `IdempotencyService`에 추가 (REQUIRES_NEW로 IN_PROGRESS 레코드 삭제).

### 4xx 캐시 정책

도메인 예외(4xx)는 글로벌 핸들러로 전파되어 응답이 만들어지므로, **Controller 단에서 4xx 응답도 명시적으로 cache**해야 함.

옵션 1: `@RestControllerAdvice` 글로벌 핸들러에 멱등키 정보를 전달하기 어려움 → 비추천
옵션 2: Controller 내 try-catch로 도메인 예외도 잡고, ErrorResponse 생성 후 cache → 채택 ✅

```java
case IdempotencyPrecheck.Proceed proceed -> {
    try {
        ...success path with caching...
    } catch (DomainException e) {
        ErrorResponse err = ErrorResponse.from(e);
        String errJson = objectMapper.writeValueAsString(err);
        idempotencyService.complete(userId, key, ..., e.httpStatus().value(), errJson);
        throw e;  // 글로벌 핸들러가 동일하게 4xx 응답 생성
    } catch (Exception e) {
        idempotencyService.discard(...);  // 5xx 미캐시
        throw e;
    }
}
```

### 예외 (`com.example.course.common.exception`)
- `InvalidIdempotencyKeyException` (400, `INVALID_IDEMPOTENCY_KEY`)
- `IdempotentRequestProcessingException` (409, `IDEMPOTENT_REQUEST_PROCESSING`)
- `IdempotentRequestMismatchException` (422, `IDEMPOTENT_REQUEST_MISMATCH`)
- 모두 `DomainException` 상속, 글로벌 핸들러 자동 매핑

### 만료 정리 — 배치 (`com.example.course.common.idempotency`)
- `IdempotencyCleanupJob` (`@Component`)
  - `@Scheduled(cron = "0 0 0 * * *")` — 매일 자정
  - `idempotencyKeyRepository.deleteExpired(now - 1day)` 호출
  - 별도 `@Transactional`
- `CourseApplication`에 `@EnableScheduling` 추가

### 테스트
- `IdempotencyServiceTest` (`@SpringBootTest`)
  - precheck — 신규 키 → Proceed
  - precheck — COMPLETED + 동일 hash → Cached
  - precheck — COMPLETED + 다른 hash → Mismatch
  - precheck — IN_PROGRESS 30초 이내 → Processing
  - precheck — IN_PROGRESS 30초 초과 → Proceed (stale 처리)
  - complete — 정상 응답 저장
  - complete — 8KB 초과 응답 → 미캐시
  - discard — IN_PROGRESS 레코드 삭제
- `IdempotencyKeyRepositoryTest` (`@DataJpaTest`)
  - `(userId, key, url, method)` UNIQUE 동작
  - `deleteExpired` 동작
- `EnrollmentIdempotencyTest` (`@SpringBootTest`)
  - `SC-ENROLL-IDEMPOTENT-01` 캐시 반환 + DB 변경 없음 확인
  - `SC-ENROLL-IDEMPOTENT-02` 본문 다름 → 422
  - `SC-ENROLL-IDEMPOTENT-03` 처리 중 → 409
  - `SC-ENROLL-IDEMPOTENT-04` 키 형식 오류 (Outline)
  - `SC-ENROLL-IDEMPOTENT-05` TTL 만료 후 재처리
  - `SC-ENROLL-IDEMPOTENT-06` IN_PROGRESS 30초 초과 stale 처리
- `IdempotencyCleanupJobTest` (`@SpringBootTest`)
  - 24시간 이전 레코드 삭제, 이내 레코드 보존

## AC

```bash
./gradlew build
./gradlew test --tests "*Idempotency*"
./gradlew test  # 전체 회귀
```

시나리오 통과:
- `SC-ENROLL-IDEMPOTENT-01~06` 전체

기존 step1~step5 모든 시나리오 회귀 통과.

## 검증 절차
1. `./gradlew build`
2. `./gradlew test`
3. (선택) bootRun 후 멱등성 키 수동 검증:
   ```bash
   # 1차 요청
   curl -X POST http://localhost:8080/api/enrollments \
     -H "Content-Type: application/json" -H "X-User-Id: 2" \
     -H "Idempotency-Key: abc-123" \
     -d '{"courseIds":[1]}' | jq
   # → 200 SUCCESS

   # 2차 동일 요청 (따닥)
   curl -X POST http://localhost:8080/api/enrollments \
     -H "Content-Type: application/json" -H "X-User-Id: 2" \
     -H "Idempotency-Key: abc-123" \
     -d '{"courseIds":[1]}' | jq
   # → 200 (1차와 동일 응답)

   # H2 콘솔에서:
   # SELECT enrollment_count FROM courses WHERE id = 1;  -- 1만 증가, 재요청에 변동 없음
   ```
