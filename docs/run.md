# 심층 검증 / 시연 가이드

> 기본 실행 절차(사전 요구사항 → 빌드 → 기동 → API 호출 → 트러블슈팅)는 [README.md](../README.md) 참조.
> 본 문서는 그 위에서 동시성·멱등성·정합성을 한 번에 검증하거나 시연 시퀀스를 따라가고 싶을 때 사용한다.

---

## 1. 5분 시연 시퀀스

처음부터 끝까지 따라가면 빌드, 핵심 검증, 기동, API 호출, 정합성 확인까지 모두 수행된다.

### Step 1 — 환경 확인 (30초)

```bash
java -version            # 21 확인
./gradlew --version
```

### Step 2 — 빌드 + 단위/슬라이스/통합 테스트 (1분)

```bash
./gradlew clean build
```

Spotless 포맷 검증과 기본 테스트가 함께 수행된다.

### Step 3 — 동시성·멱등성·정합성 핵심 검증 (1분 30초)

```bash
./gradlew test \
  --tests "*ConcurrencyTest" \
  --tests "*IdempotencyTest" \
  --tests "*IntegrityTest"
```

리포트: `build/reports/tests/test/index.html`

### Step 4 — 애플리케이션 기동 + 4개 API 호출 (2분)

```bash
./gradlew bootRun
```

권장 — **Swagger UI** (`http://localhost:8080/swagger-ui.html`):

1. `POST /api/users` → 강사(`INSTRUCTOR`) / 수강생(`STUDENT`) 각 1명 가입 (응답 `id` 메모)
2. 우상단 **Authorize** → 강사 `id` 입력
3. `POST /api/courses` → 강의 등록
4. `GET /api/courses` → `sort` dropdown(RECENT/POPULAR/RATE)으로 정렬 동작 확인
5. **Authorize** 다시 열어 수강생 `id`로 변경 → `POST /api/enrollments` 호출
6. 5번에 `Idempotency-Key` 헤더 채우고 2회 → 1차와 동일 응답 + DB 변경 없음 확인

cURL 시퀀스 대안은 [README §4](../README.md#4-api-호출--curl-대안) 참조.

### Step 5 — H2 콘솔에서 정합성 검증 (선택)

`http://localhost:8080/h2-console` 접속 후:

```sql
SELECT c.id, c.title, c.enrollment_count, COUNT(e.id) AS actual_count
FROM courses c LEFT JOIN enrollments e ON c.id = e.course_id
GROUP BY c.id, c.title, c.enrollment_count
HAVING c.enrollment_count <> COUNT(e.id);
-- 결과 행이 0개여야 정합성 통과
```

접속 정보(JDBC URL, 계정)는 [README §5](../README.md#5-h2-콘솔-선택) 참조.

---

## 2. 카테고리별 테스트 실행

레이어/관심사별로 분리 실행 가능.

```bash
# 단위·슬라이스 테스트만 (빠름)
./gradlew test --tests "*Test" \
  --tests "!*IntegrationTest" \
  --tests "!*ConcurrencyTest" \
  --tests "!*IdempotencyTest"

# 통합 테스트
./gradlew test --tests "*IntegrationTest"

# 동시성 테스트 (느림 — 별도 실행 권장)
./gradlew test --tests "*ConcurrencyTest"

# 멱등성 테스트
./gradlew test --tests "*IdempotencyTest"

# 정합성 검증
./gradlew test --tests "*IntegrityTest"
```

---

## 3. 시나리오 ID 기반 실행

`@DisplayName`에 시나리오 ID(`[SC-XXX-NN]`)가 포함되어 있어 IDE에서 검색 가능.

```bash
./gradlew test --tests "EnrollmentConcurrencyTest.enroll_정원_10_동시_100건"
```

전체 시나리오 카탈로그와 매핑 표는 [docs/testing.md](./testing.md) 참조.

---

## 4. 코드 포맷 (Spotless)

```bash
./gradlew spotlessApply   # 자동 포맷 적용
./gradlew spotlessCheck   # 위반 검출 (CI에서 자동 수행)
```

> `./gradlew build`에 포함되어 있어 빌드 시 자동 검증.

상세 룰은 [docs/rules/coding.md §7](./rules/coding.md) 참조.

---

## 5. 심화 트러블슈팅

기본 트러블슈팅(포트 충돌, JDK 미스매치, H2 접속, Spotless 실패, 한글 인코딩)은 [README §7](../README.md#7-트러블슈팅) 참조. 본 절은 심층 검증 시 마주칠 수 있는 항목만 다룬다.

### 5.1 동시성 테스트가 간헐적으로 실패

H2 LOCK_TIMEOUT 영향 가능. `application-test.yml`에서 다음 설정 확인:

```
jdbc:h2:mem:coursedb;LOCK_TIMEOUT=10000
```

테스트가 트랜잭션 롤백을 사용하지 않는지도 함께 확인 ([docs/testing.md §3.4](./testing.md)).

---

## 6. 관련 문서

- [README](../README.md) — 사전 요구사항·빠른 시작·API 호출·트러블슈팅
- [PRD](./prd.md) — 기능·비기능 요구사항
- [API 명세](./api-spec.md) — 4개 API 상세
- [테스트 전략·시나리오](./testing.md) — 시나리오 카탈로그 + 매핑 표
- [동시성·멱등성 정책](./concurrency.md) — 락 전략, 멱등키 정책
- [데이터 모델](./erd.md) — 스키마, 인덱스
- [아키텍처](./architecture.md) — 레이어, 인증, 트랜잭션 경계
- [코딩 컨벤션](./rules/coding.md)
- [Git 워크플로우](./rules/git-workflow.md)
- [리뷰 체크리스트](./rules/review-checklist.md)
