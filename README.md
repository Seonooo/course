# 강의 플랫폼 백엔드

선착순 정원 보장과 멱등성 처리를 갖춘 강의 등록·수강 신청 API.

| 항목 | 값 |
|------|---|
| 언어 / 프레임워크 | Java 21, Spring Boot 3.5 |
| DB | H2 (In-memory) |
| 빌드 도구 | Gradle Wrapper (별도 설치 불필요) |
| API 명세 | [docs/api-spec.md](./docs/api-spec.md) |

---

## 1. 사전 요구사항

| 항목 | 버전·요건 | 확인 |
|------|----------|------|
| JDK | 21 LTS ([Temurin](https://adoptium.net/) 권장) | `java -version` |
| Git | 2.x+ | `git --version` |
| 포트 8080 | 사용 중이지 않아야 함 | 충돌 시 [§7.1](#71-포트-8080-충돌) 참조 |

> Gradle은 별도 설치 불필요 — 저장소에 포함된 wrapper(`./gradlew`)를 사용한다.
> Docker도 불필요 — H2 In-memory DB가 애플리케이션 프로세스와 함께 기동된다.

### 1.1 JDK 21 확인

```bash
java -version
# openjdk version "21.x.x"
```

다른 버전 사용 중이면 [SDKMAN!](https://sdkman.io/) 또는 IDE의 JDK 설정으로 21로 전환:

```bash
sdk install java 21.0.x-tem
sdk use java 21.0.x-tem
```

---

## 2. 빠른 시작 (3 step)

```bash
# 1. 클론
git clone https://github.com/Seonooo/course.git
cd course

# 2. 빌드 (의존성 다운로드 + Spotless 포맷 검증 + 전체 테스트 실행)
./gradlew build

# 3. 실행 (포트 8080)
./gradlew bootRun
```

기동 로그에 `Started CourseApplication`이 보이면 준비 완료. 종료는 `Ctrl+C`.

### 다른 포트로 실행

```bash
./gradlew bootRun --args='--server.port=9090'
```

### 빌드 산출물(jar)로 실행

```bash
java -jar build/libs/course-*.jar
```

---

## 3. API 호출 — Swagger UI (권장)

기동 후 브라우저에서 접속:

```
http://localhost:8080/swagger-ui.html
```

4개 API를 즉석 호출할 수 있다. 인증이 필요한 API에는 자물쇠 아이콘이 표시된다.

### 3.1 Authorize — 한 번 입력, 자동 첨부

우상단 **Authorize** 버튼 클릭 → 모달에서 `X-User-Id` 값 입력 → Authorize → Close.
이후 인증 필요 API 호출 시 헤더가 자동 첨부된다.

| API | 자물쇠 | 인증 |
|-----|-------|-----|
| `POST /api/users` | ❌ | 누구나 (회원 가입) |
| `GET /api/courses` | ❌ | 누구나 |
| `POST /api/courses` | ✅ | 강사 ID (`userType=INSTRUCTOR`) |
| `POST /api/enrollments` | ✅ | 수강생 / 강사 모두 |

> `X-User-Id`는 토큰 기반 인증의 자리표시자로 사용되는 식별 헤더다. 회원 가입(`POST /api/users`) 응답의 `id`를 그대로 사용한다.

### 3.2 골든 패스 시연

1. **`POST /api/users`** — 강사(`userType=INSTRUCTOR`) 1명 가입 → 응답의 `id` 메모 (예: `1`)
2. **`POST /api/users`** — 수강생(`userType=STUDENT`) 1명 가입 → 응답의 `id` 메모 (예: `2`)
3. **Authorize** → `1` 입력 → **`POST /api/courses`** 호출 → 강의 등록 (자물쇠 아이콘 → 자동 첨부)
4. **`GET /api/courses`** — `sort` dropdown에서 `RECENT` / `POPULAR` / `RATE` 선택해 정렬 결과 확인
5. **Authorize** 다시 열어 값을 `2`로 변경 → **`POST /api/enrollments`** 호출 (수강 신청)
6. (선택) 5번 호출에 `Idempotency-Key` 헤더 채우고 2회 → 1차와 동일 응답 + DB 변경 없음 확인

---

## 4. API 호출 — cURL (대안)

### 4.1 회원 가입 — 강사

```bash
curl -X POST http://localhost:8080/api/users \
  -H "Content-Type: application/json" \
  -d '{
    "name": "Kim",
    "email": "instructor1@example.com",
    "phone": "010-1111-1111",
    "password": "Pass12",
    "userType": "INSTRUCTOR"
  }'
# → { "id": 1, ... }
```

### 4.2 회원 가입 — 수강생

```bash
curl -X POST http://localhost:8080/api/users \
  -H "Content-Type: application/json" \
  -d '{
    "name": "Lee",
    "email": "student1@example.com",
    "phone": "010-2222-2222",
    "password": "Pass12",
    "userType": "STUDENT"
  }'
# → { "id": 2, ... }
```

### 4.3 강의 등록 (강사 권한)

```bash
curl -X POST http://localhost:8080/api/courses \
  -H "Content-Type: application/json" \
  -H "X-User-Id: 1" \
  -d '{ "title": "Spring Intro", "maxCapacity": 10, "price": 50000 }'
```

### 4.4 강의 목록 — 3가지 정렬

```bash
curl "http://localhost:8080/api/courses?page=0&size=20&sort=recent"   # 최근 등록순(기본)
curl "http://localhost:8080/api/courses?sort=popular"                  # 신청자 많은 순
curl "http://localhost:8080/api/courses?sort=rate"                     # 신청률 높은 순
```

### 4.5 수강 신청 — 단건 / 다건

```bash
# 단건
curl -X POST http://localhost:8080/api/enrollments \
  -H "Content-Type: application/json" \
  -H "X-User-Id: 2" \
  -d '{ "courseIds": [1] }'

# 다건 (부분 성공/실패 가능)
curl -X POST http://localhost:8080/api/enrollments \
  -H "Content-Type: application/json" \
  -H "X-User-Id: 2" \
  -d '{ "courseIds": [1, 2, 3] }'
```

### 4.6 멱등성 키 — 따닥 방어

```bash
# 1차 — 정상 처리
curl -X POST http://localhost:8080/api/enrollments \
  -H "Content-Type: application/json" \
  -H "X-User-Id: 2" \
  -H "Idempotency-Key: abc-123-uuid" \
  -d '{ "courseIds": [1] }'

# 2차 (동일 키 + 동일 본문) — 1차와 동일 응답 반환, DB 변경 없음
curl -X POST http://localhost:8080/api/enrollments \
  -H "Content-Type: application/json" \
  -H "X-User-Id: 2" \
  -H "Idempotency-Key: abc-123-uuid" \
  -d '{ "courseIds": [1] }'
```

전체 명세는 [docs/api-spec.md](./docs/api-spec.md) 참조.

---

## 5. H2 콘솔 (선택)

스키마와 데이터를 직접 확인하려면:

```
http://localhost:8080/h2-console
```

| 항목 | 값 |
|------|---|
| Driver Class | `org.h2.Driver` |
| JDBC URL | `jdbc:h2:mem:coursedb` |
| User Name | `sa` |
| Password | (비어있음) |

> H2는 In-memory — 애플리케이션 재기동 시 데이터가 모두 초기화된다.

### 정합성 검증 쿼리

`enrollment_count` 카운터와 실제 enrollment 행 수가 일치하는지 검증:

```sql
SELECT c.id, c.title, c.enrollment_count, COUNT(e.id) AS actual_count
FROM courses c LEFT JOIN enrollments e ON c.id = e.course_id
GROUP BY c.id, c.title, c.enrollment_count
HAVING c.enrollment_count <> COUNT(e.id);
-- 결과 행이 0개여야 통과
```

---

## 6. 테스트 실행

전체 테스트 (단위 + 슬라이스 + 통합 + 동시성 + 멱등성):

```bash
./gradlew test
```

결과 리포트: `build/reports/tests/test/index.html`

특정 카테고리만:

```bash
./gradlew test --tests "*ConcurrencyTest"     # 동시성
./gradlew test --tests "*IdempotencyTest"     # 멱등성
./gradlew test --tests "*IntegrityTest"       # 정합성
./gradlew test --tests "*IntegrationTest"     # 통합
```

전체 시나리오 카탈로그와 시연 시퀀스는 [docs/testing.md](./docs/testing.md), [docs/run.md](./docs/run.md) 참조.

---

## 7. 트러블슈팅

### 7.1 포트 8080 충돌

```
Web server failed to start. Port 8080 was already in use.
```

다른 포트로 실행:

```bash
./gradlew bootRun --args='--server.port=9090'
```

### 7.2 JDK 버전 미스매치

```
> Could not target platform: 'Java SE 21' using tool chain: 'JDK 17'.
```

JDK 21로 전환 — [§1.1](#11-jdk-21-확인) SDKMAN! 명령 참조.

### 7.3 H2 콘솔 접속 안 됨

- 애플리케이션이 실행 중인지 확인 (`./gradlew bootRun` 로그)
- `application.yml`에서 `spring.h2.console.enabled=true` 확인

### 7.4 Spotless 빌드 실패

```bash
./gradlew spotlessApply   # 자동 수정
./gradlew build           # 재빌드
```

### 7.5 Windows + Git Bash + cURL — 한글 본문 인코딩 깨짐

OS 코드페이지(cp949)와 UTF-8 사이 변환이 깨져 `400 INVALID_REQUEST` 응답이 발생할 수 있다. 해결:

1. 본문을 파일로 분리 후 `--data-binary @body.json`:
   ```bash
   echo '{"name":"Hong","email":"hong@example.com",...}' > body.json
   curl -X POST http://localhost:8080/api/users \
     -H "Content-Type: application/json" \
     --data-binary @body.json
   ```
2. Swagger UI 사용 (브라우저는 UTF-8 기본)
3. PowerShell / IntelliJ HTTP Client / Postman 사용

---

## 8. 더 알아보기

| 문서 | 내용 |
|------|------|
| [docs/api-spec.md](./docs/api-spec.md) | 4개 API 상세 + 에러 카탈로그 |
| [docs/architecture.md](./docs/architecture.md) | 시스템 구조 · 레이어 · 인증 · 트랜잭션 경계 |
| [docs/concurrency.md](./docs/concurrency.md) | 정원 보장(조건부 UPDATE) + 멱등성 정책 |
| [docs/erd.md](./docs/erd.md) | 데이터 모델 · 인덱스 · 제약 |
| [docs/testing.md](./docs/testing.md) | 테스트 전략 + Gherkin 시나리오 + 매핑 표 |
| [docs/run.md](./docs/run.md) | 5분 시연 시퀀스 + 심층 검증 절차 |
| [docs/prd.md](./docs/prd.md) | 기능 / 비기능 요구사항 |
| [docs/rules/](./docs/rules/) | 문서 · 코딩 · Git 워크플로 룰 |
