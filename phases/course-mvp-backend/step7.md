# Step 7 — 동시성 테스트 + 정합성 검증

## 의존 컨텍스트
- `docs/concurrency.md` §2 정원 보장, §3 멱등성, §6 카운터 정합성, §7 검증 시나리오
- `docs/testing.md` §3.4 동시성 테스트 패턴, §12.5 동시성 시나리오, §12.7 정합성 검증
- `docs/rules/review-checklist.md` §4 평가 시연 사전 검증
- 이미 작성된 동시성 테스트:
  - `UserSignUpConcurrencyTest` — `SC-USER-CONCURRENCY-01` (step1)
  - `EnrollmentIdempotencyTest` — `SC-ENROLL-IDEMPOTENT-01~06` (step6)

## 작업

### 테스트 데이터 — `@Sql` 스크립트

`src/test/resources/concurrency-data.sql` 작성:

```sql
-- 강사 1명
INSERT INTO users (id, name, email, phone, password_hash, user_type, created_at)
VALUES (1, '김강사', 'instructor1@example.com', '010-1111-1111', '{bcrypt-hash}', 'INSTRUCTOR', NOW());

-- 정원 10명 강의 1개 (CONCURRENCY-01용)
INSERT INTO courses (id, title, max_capacity, price, enrollment_count, instructor_id, created_at)
VALUES (100, '동시성 테스트 강의', 10, 0, 0, 1, NOW());

-- 다중 강의용 (CONCURRENCY-03용 — 데드락 검증)
INSERT INTO courses (id, title, max_capacity, price, enrollment_count, instructor_id, created_at)
VALUES (101, '동시성 테스트 강의 B', 100, 0, 0, 1, NOW()),
       (102, '동시성 테스트 강의 C', 100, 0, 0, 1, NOW());

-- 100명의 수강생 (CONCURRENCY-01·03용)
-- 동적 INSERT 또는 일괄 VALUES 행 100개
INSERT INTO users (id, name, email, phone, password_hash, user_type, created_at) VALUES
(2, '수강생2', 'student2@example.com', '010-1000-0002', '{bcrypt-hash}', 'STUDENT', NOW()),
(3, '수강생3', 'student3@example.com', '010-1000-0003', '{bcrypt-hash}', 'STUDENT', NOW()),
-- ... 101까지 반복
(101, '수강생101', 'student101@example.com', '010-1000-0101', '{bcrypt-hash}', 'STUDENT', NOW());
```

> BCrypt 해시는 정적 상수로 통일 (`Pass12`의 해시 1개) — 테스트 setup 단순화.

### 동시성 테스트 (`com.example.course.enrollment` 패키지)

#### `EnrollmentConcurrencyTest` (`@SpringBootTest`)

```java
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Sql("/concurrency-data.sql")
class EnrollmentConcurrencyTest {
    // CountDownLatch 패턴 (testing.md §3.4)
}
```

#### 시나리오별 테스트 메서드

##### `SC-ENROLL-CONCURRENCY-01` — 정원 10명, 동시 100건
- Setup: course id=100 (정원 10), 100명의 수강생 (id 2~101)
- 100개 스레드가 동일 course=100 신청 동시 시도
- 검증:
  - 응답 SUCCESS 정확히 10건
  - 응답 FAILED(`COURSE_FULL`) 정확히 90건
  - DB: `courses.enrollment_count = 10`
  - DB: `enrollments WHERE course_id = 100` 정확히 10건

##### `SC-ENROLL-CONCURRENCY-02` — 동일 회원 동시 5건
- Setup: course id=100, 사용자 id=2
- 5개 스레드가 (user=2, course=100) 동시 신청
- 검증:
  - 응답 SUCCESS 정확히 1건
  - 4건은 `DUPLICATE_ENROLLMENT` 또는 `IDEMPOTENT_REQUEST_PROCESSING` (key 미사용 시 전자)
  - DB: `enrollments WHERE user_id=2 AND course_id=100` 정확히 1건
  - DB: `courses.enrollment_count = 1`

##### `SC-ENROLL-CONCURRENCY-03` — 다중 강의 동시 신청 데드락 미발생
- Setup: courses 100,101,102 (모두 정원 충분), 50명 수강생
- 각 수강생이 무작위 순서로 `[100, 101, 102]` 신청 동시 시도
- 검증:
  - 모든 요청 5초 이내 응답 수신
  - `CannotAcquireLockException` 또는 데드락 예외 발생 0건
  - DB: 총 enrollments 레코드 수 = 50 × 3 = 150
  - DB: 각 course의 enrollment_count = 50

### 정합성 검증 (`SC-ENROLL-INTEGRITY-01`)

#### `EnrollmentIntegrityTest` (`@SpringBootTest` + `@TestMethodOrder(OrderAnnotation.class)`)

다른 동시성/멱등성 테스트가 모두 끝난 후 **마지막에 실행**되도록 강제.

```java
@Order(Integer.MAX_VALUE)
@Test
@DisplayName("[SC-ENROLL-INTEGRITY-01] 카운터와 실제 레코드 수 일치")
void counter_matches_actual_records() {
    List<Object[]> mismatches = entityManager.createNativeQuery("""
        SELECT c.id, c.enrollment_count, COUNT(e.id) AS actual
        FROM courses c LEFT JOIN enrollments e ON c.id = e.course_id
        GROUP BY c.id, c.enrollment_count
        HAVING c.enrollment_count <> COUNT(e.id)
        """).getResultList();

    assertThat(mismatches).as("카운터와 실제 레코드 불일치 행").isEmpty();
}
```

> `@TestMethodOrder` 적용 위치 결정: 본 테스트가 다른 동시성 테스트와 같은 클래스에 있으면 `@Order` 사용 가능. 별도 클래스라면 클래스 단위 실행 순서를 보장할 수 없으므로 **자체 `@Sql` setup으로 시나리오를 재현 + 검증**하는 방식이 더 견고함. 후자 권장.

### CountDownLatch 헬퍼 (선택)

반복되는 동시 실행 패턴을 헬퍼로 분리:

```java
// src/test/java/.../support/ConcurrencyTestSupport.java
public class ConcurrencyTestSupport {
    public static void runConcurrently(int threadCount, IntConsumer task) throws InterruptedException {
        ExecutorService executor = Executors.newFixedThreadPool(Math.min(threadCount, 32));
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threadCount);

        for (int i = 0; i < threadCount; i++) {
            final int idx = i;
            executor.submit(() -> {
                try {
                    ready.countDown();
                    start.await();
                    task.accept(idx);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
        }
        ready.await();
        start.countDown();
        done.await();
        executor.shutdown();
    }
}
```

### N+1 검증 (`SC-COURSE-LIST-NPLUS1-01`) 

이미 step2에서 작성. 본 step의 회귀 검증에서 함께 통과 확인.

## AC

```bash
./gradlew build
./gradlew test --tests "*Concurrency*" --tests "*Integrity*" --tests "*NPlusOne*"
./gradlew test  # 전체 회귀
```

다음 시나리오 통과:
- `SC-ENROLL-CONCURRENCY-01` 정원 10, 동시 100 → 정확히 10건 성공
- `SC-ENROLL-CONCURRENCY-02` 동일 회원 동시 → 1건만 성공
- `SC-ENROLL-CONCURRENCY-03` 다중 강의 동시 → 데드락 미발생, 응답 시간 정상
- `SC-ENROLL-INTEGRITY-01` 카운터 ↔ 레코드 정확히 일치
- `SC-USER-CONCURRENCY-01` (step1, 회귀)
- `SC-COURSE-LIST-NPLUS1-01` (step2, 회귀)

기존 step1~step6 모든 시나리오 회귀 통과.

## 검증 절차

1. `./gradlew build`
2. `./gradlew test --tests "*Concurrency*" --tests "*Integrity*"`
3. `./gradlew test` (전체)
4. (선택) bootRun 후 H2 콘솔에서 정합성 쿼리 수동 확인:
   ```sql
   SELECT c.id, c.enrollment_count, COUNT(e.id)
   FROM courses c LEFT JOIN enrollments e ON c.id = e.course_id
   GROUP BY c.id HAVING c.enrollment_count <> COUNT(e.id);
   -- 결과 0행 = 정합성 통과
   ```
