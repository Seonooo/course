# 실행 절차

> 평가/검증을 위한 0부터 실행 가능한 가이드.
> 문서만 보고 따라했을 때 그대로 실행 가능해야 한다 (PRD §6.5).

---

## 1. 사전 요구사항

| 항목 | 버전·요건 | 비고 |
|------|----------|------|
| JDK | **21 LTS** (Temurin / Adoptium 권장) | `java -version`으로 확인 |
| Git | 2.x+ | 저장소 클론 |
| OS | macOS / Linux / Windows | Bash 또는 PowerShell |
| Gradle | **불필요** | Wrapper(`./gradlew`) 사용 |
| Docker | **불필요** | H2 In-memory DB |

### JDK 21 확인

```bash
java -version
# openjdk version "21.x.x"
```

> 다른 버전 사용 중이면 [SDKMAN!](https://sdkman.io/) 또는 IDE의 JDK 설정으로 21로 전환.

---

## 2. 클론 & 빌드

```bash
git clone <repository-url>
cd course
./gradlew build
```

빌드 단계에서 다음이 자동 수행된다:
- 의존성 다운로드
- Spotless 포맷 검증 (`./gradlew spotlessCheck` 포함)
- 단위·슬라이스·통합 테스트 실행

빌드 결과: `build/libs/course-*.jar`

---

## 3. 애플리케이션 실행

```bash
./gradlew bootRun
```

- 기본 포트: **8080**
- H2 In-memory DB 자동 기동
- 종료: `Ctrl+C`

### 다른 포트로 실행

```bash
./gradlew bootRun --args='--server.port=9090'
```

### 빌드 산출물로 실행

```bash
java -jar build/libs/course-*.jar
```

---

## 3.5 Swagger UI 접속

애플리케이션 기동 후 다음 경로에서 라이브 테스트 가능:

| 경로 | 설명 |
|------|------|
| `http://localhost:8080/swagger-ui.html` | 브라우저 UI (302 → `/swagger-ui/index.html`) |
| `http://localhost:8080/v3/api-docs` | OpenAPI 3.1 JSON 스펙 |

Swagger UI에서 4개 API ([User](./api-spec.md#41-post-apiusers--회원-가입) / [Course](./api-spec.md#42-post-apicourses--강의-등록) 2개 / [Enrollment](./api-spec.md#44-post-apienrollments--수강-신청))를 즉석 호출할 수 있다.

### Authorize — `X-User-Id` 한 번 입력 → 인증 API에 자동 첨부

인증이 필요한 메서드에는 **자물쇠 아이콘**이 표시된다. 우상단 **Authorize** 버튼을 클릭하면 모달에서 `X-User-Id` 값을 한 번만 입력하면 되고, 이후 호출 시 해당 헤더가 자동으로 첨부된다.

| API | 자물쇠 표시 | 비고 |
|-----|------------|------|
| `POST /api/users` | ❌ | 비로그인 (회원가입) |
| `GET /api/courses` | ❌ | 누구나 조회 가능 |
| `POST /api/courses` | ✅ | 강사 (`userType=INSTRUCTOR`) ID 입력 |
| `POST /api/enrollments` | ✅ | 수강생/강사 모두 가능 |

> **구현 메모**: `OperationCustomizer`가 `@LoginUser` 파라미터를 가진 핸들러에 `SecurityRequirement`를 자동 부착한다. 컨트롤러에 별도 어노테이션을 달지 않아도 된다. 향후 새 엔드포인트도 `@LoginUser`만 사용하면 자동 적용 → 어노테이션 누락에 의한 drift 방지.

> ⚠️ **명세의 단일 출처(SoT)는 [api-spec.md](./api-spec.md)** 이며, Swagger UI는 자동 추출 정보 + 최소 어노테이션(`@Tag`, `@Operation` summary)으로 동작한다. 시나리오 ID·동시성/멱등성 정책·에러 카탈로그·예제 등 상세는 모두 마크다운 docs를 참조한다 — Swagger UI에는 의도적으로 `@ApiResponse` 다중 어노테이션을 두지 않는다 (drift 방지).

---

## 4. H2 콘솔 접속

| 항목 | 값 |
|------|---|
| URL | `http://localhost:8080/h2-console` |
| Driver Class | `org.h2.Driver` |
| JDBC URL | `jdbc:h2:mem:coursedb` |
| User Name | `sa` |
| Password | (비어있음) |

### 기본 검증 쿼리

```sql
SELECT * FROM users;
SELECT * FROM courses;
SELECT * FROM enrollments;
SELECT * FROM idempotency_keys;
```

### 정합성 검증 쿼리 (PRD §6.2)

```sql
SELECT c.id, c.title, c.enrollment_count, COUNT(e.id) AS actual_count
FROM courses c LEFT JOIN enrollments e ON c.id = e.course_id
GROUP BY c.id, c.title, c.enrollment_count
HAVING c.enrollment_count <> COUNT(e.id);
-- 결과 행이 0개여야 정합성 통과
```

---

## 5. API 호출 예시 — cURL

### 5.1 회원 가입 — 강사

```bash
curl -X POST http://localhost:8080/api/users \
  -H "Content-Type: application/json" \
  -d '{
    "name": "김강사",
    "email": "instructor1@example.com",
    "phone": "010-1111-1111",
    "password": "Pass12",
    "userType": "INSTRUCTOR"
  }'
```

응답:
```json
{ "id": 1, "name": "김강사", "email": "instructor1@example.com", "userType": "INSTRUCTOR", "createdAt": "..." }
```

### 5.2 회원 가입 — 수강생

```bash
curl -X POST http://localhost:8080/api/users \
  -H "Content-Type: application/json" \
  -d '{
    "name": "이수강",
    "email": "student1@example.com",
    "phone": "010-2222-2222",
    "password": "Pass12",
    "userType": "STUDENT"
  }'
# id=2 발급 가정
```

### 5.3 강의 등록 (강사 권한)

```bash
curl -X POST http://localhost:8080/api/courses \
  -H "Content-Type: application/json" \
  -H "X-User-Id: 1" \
  -d '{
    "title": "스프링 입문",
    "maxCapacity": 10,
    "price": 50000
  }'
```

### 5.4 강의 목록 조회 — 3가지 정렬

```bash
# 최근 등록순 (기본)
curl "http://localhost:8080/api/courses?page=0&size=20&sort=recent"

# 신청자 많은 순
curl "http://localhost:8080/api/courses?sort=popular"

# 신청률 높은 순
curl "http://localhost:8080/api/courses?sort=rate"
```

### 5.5 수강 신청 — 단건

```bash
curl -X POST http://localhost:8080/api/enrollments \
  -H "Content-Type: application/json" \
  -H "X-User-Id: 2" \
  -d '{ "courseIds": [1] }'
```

### 5.6 수강 신청 — 다건 (부분 성공/실패 가능)

```bash
curl -X POST http://localhost:8080/api/enrollments \
  -H "Content-Type: application/json" \
  -H "X-User-Id: 2" \
  -d '{ "courseIds": [1, 2, 3] }'
```

### 5.7 멱등성 키를 사용한 따닥 방어

```bash
# 1차 요청
curl -X POST http://localhost:8080/api/enrollments \
  -H "Content-Type: application/json" \
  -H "X-User-Id: 2" \
  -H "Idempotency-Key: abc-123-uuid" \
  -d '{ "courseIds": [1] }'

# 2차 요청 (동일 키 + 동일 본문) — 1차와 동일한 응답 반환, DB 변경 없음
curl -X POST http://localhost:8080/api/enrollments \
  -H "Content-Type: application/json" \
  -H "X-User-Id: 2" \
  -H "Idempotency-Key: abc-123-uuid" \
  -d '{ "courseIds": [1] }'
```

전체 API 명세는 [api-spec.md](./api-spec.md) 참조.

---

## 6. 테스트 실행

### 6.1 전체 테스트

```bash
./gradlew test
```

결과 리포트: `build/reports/tests/test/index.html`

### 6.2 레이어별 실행

```bash
# 단위·슬라이스 테스트만 (빠름)
./gradlew test --tests "*Test" \
  --tests "!*IntegrationTest" \
  --tests "!*ConcurrencyTest" \
  --tests "!*IdempotencyTest"

# 통합 테스트
./gradlew test --tests "*IntegrationTest"

# 동시성 테스트 (느림, 별도 실행 권장)
./gradlew test --tests "*ConcurrencyTest"

# 멱등성 테스트
./gradlew test --tests "*IdempotencyTest"

# 정합성 검증
./gradlew test --tests "*IntegrityTest"
```

### 6.3 특정 시나리오 실행

`@DisplayName`에 시나리오 ID(`[SC-XXX-NN]`)가 포함되어 있어 IDE에서 검색 가능.

```bash
./gradlew test --tests "EnrollmentConcurrencyTest.enroll_정원_10_동시_100건"
```

### 6.4 평가자용 빠른 검증 시퀀스

```bash
# 1. 빌드 + 비-동시성 테스트
./gradlew clean build

# 2. 동시성·멱등성·정합성 핵심 시나리오
./gradlew test \
  --tests "*ConcurrencyTest" \
  --tests "*IdempotencyTest" \
  --tests "*IntegrityTest"

# 3. 결과 리포트
# macOS:  open build/reports/tests/test/index.html
# Linux:  xdg-open build/reports/tests/test/index.html
# Win:    start build/reports/tests/test/index.html
```

---

## 7. 코드 포맷

### 자동 포맷 적용

```bash
./gradlew spotlessApply
```

### 포맷 위반 검출 (CI에서 자동 수행)

```bash
./gradlew spotlessCheck
```

> `./gradlew build`에 포함되어 있어 빌드 시 자동 검증.

상세 룰: [rules/coding.md §7](./rules/coding.md)

---

## 8. 트러블슈팅

### 포트 8080 충돌

```
Web server failed to start. Port 8080 was already in use.
```

→ 다른 포트로 실행:
```bash
./gradlew bootRun --args='--server.port=9090'
```

### JDK 버전 미스매치

```
> Could not target platform: 'Java SE 21' using tool chain: 'JDK 17'.
```

→ JDK 21로 전환. SDKMAN! 사용 시:
```bash
sdk install java 21.0.x-tem
sdk use java 21.0.x-tem
```

### H2 콘솔 접속 안 됨

- 애플리케이션이 실행 중인지 확인 (`./gradlew bootRun` 로그)
- `application.yml`에서 `spring.h2.console.enabled=true` 확인

### 동시성 테스트가 간헐적으로 실패

- H2 LOCK_TIMEOUT 영향 가능. `application-test.yml`에서 `jdbc:h2:mem:coursedb;LOCK_TIMEOUT=10000` 설정 확인.
- 테스트가 트랜잭션 롤백을 사용하지 않는지 확인 ([testing.md §3.4](./testing.md))

### Spotless 빌드 실패

```bash
./gradlew spotlessApply  # 자동 수정
./gradlew build           # 재빌드
```

### Windows에서 cURL 한글 본문 — 인코딩 깨짐

Windows + Git Bash + cURL 조합에서 한글 본문 시 OS 코드페이지(cp949)와 UTF-8 사이 변환이 깨져 `400 INVALID_REQUEST` 응답이 발생할 수 있다.

**해결**:

1. 본문을 파일로 분리 후 `--data-binary @file.json`:
   ```bash
   echo '{"name":"홍길동","email":"hong@example.com","phone":"010-1234-5678","password":"Pass12","userType":"STUDENT"}' > body.json
   curl -X POST http://localhost:8080/api/users -H "Content-Type: application/json" --data-binary @body.json
   ```
2. PowerShell 또는 IDE의 HTTP 클라이언트(IntelliJ HTTP Client, Bruno, Postman) 사용
3. WSL 또는 Linux/macOS 터미널 사용 (UTF-8 기본)

---

## 9. 평가용 5분 시연 시퀀스

### Step 1 — 환경 확인 (30초)
```bash
java -version            # 21 확인
./gradlew --version
```

### Step 2 — 빌드 + 단위/슬라이스 테스트 (1분)
```bash
./gradlew clean build
```

### Step 3 — 동시성·멱등성·정합성 검증 (1분 30초)
```bash
./gradlew test \
  --tests "*ConcurrencyTest" \
  --tests "*IdempotencyTest" \
  --tests "*IntegrityTest"
```

### Step 4 — 애플리케이션 기동 + 4개 API 호출 (2분)
```bash
./gradlew bootRun
```

권장 — **Swagger UI** (`http://localhost:8080/swagger-ui.html`):
1. `POST /api/users` 호출 → 강사(`INSTRUCTOR`) 1, 수강생(`STUDENT`) 1 가입 (응답의 `id` 메모)
2. 우상단 **Authorize** 클릭 → `X-User-Id` 값에 강사 id 입력 → Authorize → Close
3. `POST /api/courses` 호출 → 강의 등록 (자물쇠 아이콘 → 자동 첨부)
4. `GET /api/courses` 호출 — `sort` dropdown에서 RECENT/POPULAR/RATE 선택해 정렬 결과 확인
5. **Authorize** 다시 열어 수강생 id로 변경 → `POST /api/enrollments` 호출
6. (선택) 동일 호출에 `Idempotency-Key` 헤더 채우고 2회 → 1차와 동일 응답 + DB 변경 없음 확인

또는 cURL — 별도 터미널에서 위 §5의 cURL 시퀀스 실행 (회원가입 → 강의등록 → 목록조회 → 신청).

### Step 5 — H2 콘솔에서 정합성 쿼리 (선택)
- `http://localhost:8080/h2-console` 접속
- 정합성 검증 쿼리 실행 (§4 참조)

---

## 10. 관련 문서

- [PRD](./prd.md) — 기능·비기능 요구사항
- [API 명세](./api-spec.md) — 4개 API 상세
- [테스트 전략·시나리오](./testing.md) — 시나리오 카탈로그 + 매핑 표
- [동시성·멱등성 정책](./concurrency.md) — 락 전략, 멱등키 정책
- [데이터 모델](./erd.md) — 스키마, 인덱스
- [아키텍처](./architecture.md) — 레이어, 인증, 트랜잭션 경계
- [코딩 컨벤션](./rules/coding.md)
- [Git 워크플로우](./rules/git-workflow.md)
- [리뷰 체크리스트](./rules/review-checklist.md)
