# API 명세

> 강의 플랫폼 백엔드 API 스펙.
> 데이터 모델은 [erd.md](./erd.md), 동시성/멱등성 정책은 [concurrency.md](./concurrency.md), 시나리오는 [testing.md](./testing.md) 참조.

---

## 1. 개요

| 항목 | 값 |
|------|---|
| Base URL | `http://localhost:8080` (MVP 기준) |
| Content-Type | `application/json; charset=utf-8` |
| 시간 형식 | ISO-8601 (`2026-04-30T10:15:30Z`) |
| 문자 인코딩 | UTF-8 |

---

## 2. 공통 정책

### 2.1 인증 — `X-User-Id` 헤더

MVP 간이 인증. 클라이언트는 인증된 사용자 ID를 `X-User-Id` 헤더로 전달한다. 상세는 [architecture.md §5](./architecture.md) 참조.

| 헤더 | 형식 | 설명 |
|------|------|------|
| `X-User-Id` | 양의 정수 | 인증된 회원 ID |

- 헤더 누락 시 → `401 UNAUTHORIZED`
- 존재하지 않는 회원 ID → `401 UNAUTHORIZED`
- 권한 부족 (예: 수강생이 강의 등록) → `403 FORBIDDEN`

> ⚠️ **운영 환경 사용 금지**: 본 방식은 평가/MVP 한정. 운영에서는 JWT 등 인증 토큰으로 대체.

### 2.2 응답 포맷

#### 성공 응답

성공 응답 본문은 각 API의 도메인 데이터를 그대로 반환한다 (envelope 없음).

```json
{
  "id": 1,
  "name": "..."
}
```

#### 에러 응답 — 공통 형식

```json
{
  "code": "DUPLICATE_EMAIL",
  "message": "이미 등록된 이메일입니다.",
  "details": {
    "field": "email"
  }
}
```

| 필드 | 타입 | 설명 |
|------|------|------|
| `code` | string | 에러 식별자 (전역 카탈로그). [§3](#3-에러-코드-카탈로그) |
| `message` | string | 사용자/개발자용 메시지 (한국어) |
| `details` | object \| null | 추가 컨텍스트 (검증 위반 필드명 등) |

### 2.3 멱등성 — `Idempotency-Key`

상세 정책은 [concurrency.md §3](./concurrency.md) 참조. 본 섹션은 API 사용자 관점의 요약.

| 항목 | 값 |
|------|---|
| 헤더 | `Idempotency-Key` |
| 적용 대상 | `POST /api/enrollments` (선택 헤더) |
| 키 형식 | UUID v4 권장. 1~300자 문자열 |
| 식별 조합 | `(user_id, key, request_url, http_method)` |
| TTL | 1일 (24시간) |
| 처리 중 타임아웃 | 30초 |

#### 충돌 응답 표

| 상황 | HTTP | `code` |
|------|------|--------|
| 키 형식 오류 (300자 초과 등) | 400 | `INVALID_IDEMPOTENCY_KEY` |
| 동일 키 + 동일 본문 + 처리 완료 | 200 | (저장된 응답 그대로 반환) |
| 동일 키 + 동일 본문 + 처리 중 | 409 | `IDEMPOTENT_REQUEST_PROCESSING` |
| 동일 키 + **다른 본문** | 422 | `IDEMPOTENT_REQUEST_MISMATCH` |

> 응답 본문이 8KB를 초과하면 멱등성 캐시를 적용하지 않고 매번 재처리한다. [concurrency.md §3.5](./concurrency.md) 참조.

### 2.4 페이지네이션 / 정렬 공통 파라미터

오프셋 기반 페이지네이션. 채택 사유는 [architecture.md §9.2](./architecture.md) 참조.

| 파라미터 | 타입 | 기본값 | 제약 | 설명 |
|---------|------|-------|------|------|
| `page` | int | 0 | >= 0 | 0부터 시작 |
| `size` | int | 20 | 1~100 | 페이지당 항목 수 |
| `sort` | string | `recent` | enum | API별 허용 값 명시 |

#### 페이지 응답 공통 형식

```json
{
  "content": [ ... ],
  "page": 0,
  "size": 20,
  "totalElements": 153,
  "totalPages": 8
}
```

### 2.5 검증 실패 응답

Bean Validation 위반 시:

```json
{
  "code": "INVALID_REQUEST",
  "message": "입력값 검증에 실패했습니다.",
  "details": {
    "violations": [
      { "field": "email", "reason": "이메일 형식이 아닙니다." },
      { "field": "phone", "reason": "필수 입력 항목입니다." }
    ]
  }
}
```

---

## 3. 에러 코드 카탈로그

### 3.1 분류 체계

모든 에러 코드는 **3축 분류**로 관리한다. 클라이언트는 본 분류를 보고 사용자 메시지/재시도 처리를 일관되게 구현할 수 있다.

| 축 | 값 | 설명 |
|----|-----|------|
| **도메인** | `USER` / `COURSE` / `ENROLLMENT` / `IDEMPOTENCY` / `AUTH` / `COMMON` / `SYSTEM` | 코드가 속한 비즈니스 영역 |
| **카테고리** | `VALIDATION` / `AUTHENTICATION` / `AUTHORIZATION` / `NOT_FOUND` / `DUPLICATE` / `BUSINESS_RULE` / `CONCURRENCY` / `SYSTEM` | 에러의 성격 |
| **재시도 가능성** | `NO` / `YES (잠시 후)` / `YES (백오프 후)` | 같은 요청을 그대로 다시 보낼 수 있는가 |

### 3.2 명명 규칙

- 형식: `{DOMAIN_HINT}_{NATURE}` (예: `DUPLICATE_EMAIL`, `COURSE_FULL`).
- 표기: SCREAMING_SNAKE_CASE.
- 도메인 힌트는 가독성에 따라 명사로 대체 가능 (예: `EMAIL`).
- 새 코드 추가 시 본 카탈로그(§3.3)에 분류 3축을 함께 기재한다.

### 3.3 카탈로그

| `code` | HTTP | 도메인 | 카테고리 | 재시도 | 발생 조건 |
|--------|------|-------|---------|-------|----------|
| `INVALID_REQUEST` | 400 | COMMON | VALIDATION | NO | Bean Validation / 형식 오류 |
| `INVALID_IDEMPOTENCY_KEY` | 400 | IDEMPOTENCY | VALIDATION | NO | 키 형식/길이 오류 (300자 초과 등) |
| `INVALID_PAGE_PARAMETER` | 400 | COMMON | VALIDATION | NO | 페이지/사이즈/정렬 파라미터 오류 |
| `UNAUTHORIZED` | 401 | AUTH | AUTHENTICATION | NO (재인증 필요) | `X-User-Id` 누락 / 존재하지 않는 ID |
| `FORBIDDEN` | 403 | AUTH | AUTHORIZATION | NO | 권한 부족 (수강생의 강의 등록 등) |
| `COURSE_NOT_FOUND` | 404 | COURSE | NOT_FOUND | NO | 존재하지 않는 강의 ID |
| `DUPLICATE_EMAIL` | 409 | USER | DUPLICATE | NO | 이미 가입된 이메일 |
| `DUPLICATE_ENROLLMENT` | 409 | ENROLLMENT | DUPLICATE | NO | 동일 강의 중복 신청 |
| `COURSE_FULL` | 409 | ENROLLMENT | BUSINESS_RULE | NO | 정원 초과 |
| `IDEMPOTENT_REQUEST_PROCESSING` | 409 | IDEMPOTENCY | CONCURRENCY | **YES (잠시 후)** | 동일 멱등키 처리 중 |
| `PASSWORD_POLICY_VIOLATION` | 422 | USER | VALIDATION | NO | 비밀번호 정책 위반 |
| `IDEMPOTENT_REQUEST_MISMATCH` | 422 | IDEMPOTENCY | VALIDATION | NO | 동일 멱등키 + 다른 본문 |
| `INTERNAL_ERROR` | 500 | SYSTEM | SYSTEM | **YES (백오프 후)** | 서버 내부 오류 |

### 3.4 재시도 가이드 (클라이언트용)

| 재시도 값 | 동작 권장 |
|----------|----------|
| `NO` | 같은 요청은 동일하게 실패. **입력 수정 또는 사용자 액션** 필요. |
| `NO (재인증 필요)` | 인증 정보 갱신 후 재시도. |
| `YES (잠시 후)` | 100~500ms 후 동일 요청 재시도 가능 (멱등성 키 동일 유지). |
| `YES (백오프 후)` | 지수 백오프 (1s → 2s → 4s ...) 권장, **최대 3회**. |

### 3.5 도메인별 그룹 (조회 편의)

| 도메인 | 코드 |
|-------|------|
| USER | `DUPLICATE_EMAIL`, `PASSWORD_POLICY_VIOLATION` |
| COURSE | `COURSE_NOT_FOUND` |
| ENROLLMENT | `DUPLICATE_ENROLLMENT`, `COURSE_FULL` |
| IDEMPOTENCY | `INVALID_IDEMPOTENCY_KEY`, `IDEMPOTENT_REQUEST_PROCESSING`, `IDEMPOTENT_REQUEST_MISMATCH` |
| AUTH | `UNAUTHORIZED`, `FORBIDDEN` |
| COMMON | `INVALID_REQUEST`, `INVALID_PAGE_PARAMETER` |
| SYSTEM | `INTERNAL_ERROR` |

---

## 4. API 명세

### 4.1 `POST /api/users` — 회원 가입

#### 개요

- **목적**: 신규 사용자가 시스템에 등록되어 강의 등록 또는 수강 신청을 할 수 있도록 한다.
- **사용 시나리오**: 비로그인 사용자가 회원 가입 폼을 통해 호출. 가입 즉시 사용 가능.
- **관련 PRD**: §5.1
- **권한**: 비로그인

#### 요청

```http
POST /api/users
Content-Type: application/json

{
  "name": "홍길동",
  "email": "hong@example.com",
  "phone": "010-1234-5678",
  "password": "Pass12",
  "userType": "STUDENT"
}
```

| 필드 | 타입 | 제약 |
|------|------|------|
| `name` | string | 필수, 1~50자 |
| `email` | string | 필수, 이메일 형식, 시스템 전체 유일 |
| `phone` | string | 필수, 휴대폰 번호 형식 |
| `password` | string | 필수, 6~10자, 영소/영대/숫자 중 2종 이상 조합 |
| `userType` | string | 필수, `STUDENT` 또는 `INSTRUCTOR` |

#### 응답 (201 Created)

```json
{
  "id": 1,
  "name": "홍길동",
  "email": "hong@example.com",
  "userType": "STUDENT",
  "createdAt": "2026-04-30T10:15:30Z"
}
```

> `password`, `phone`은 응답에 포함하지 않는다.

#### 케이스 표

| HTTP | `code` | 발생 조건 | 시나리오 ID |
|------|--------|----------|-------------|
| 201 | — | 정상 가입 | `SC-USER-01` |
| 400 | `INVALID_REQUEST` | 필수 필드 누락 / 형식 오류 | `SC-USER-02` |
| 422 | `PASSWORD_POLICY_VIOLATION` | 비밀번호 길이/조합 위반 | `SC-USER-03` |
| 409 | `DUPLICATE_EMAIL` | 이미 가입된 이메일 | `SC-USER-04` |

#### 예제 — 비밀번호 정책 위반

```http
POST /api/users
{
  "name": "홍길동",
  "email": "hong@example.com",
  "phone": "010-1234-5678",
  "password": "abcdef",
  "userType": "STUDENT"
}
```

```json
HTTP/1.1 422 Unprocessable Entity

{
  "code": "PASSWORD_POLICY_VIOLATION",
  "message": "비밀번호는 영문 대/소문자, 숫자 중 2종 이상을 포함해야 합니다.",
  "details": {
    "field": "password",
    "rule": "AT_LEAST_TWO_CHARACTER_TYPES"
  }
}
```

---

### 4.2 `POST /api/courses` — 강의 등록

#### 개요

- **목적**: 강사 회원이 자신이 운영할 강의를 시스템에 등록하여 수강생에게 노출시킨다.
- **사용 시나리오**: 로그인한 강사가 강의 정보(제목, 정원, 가격)를 입력해 호출. 등록 즉시 강의 목록에 노출.
- **관련 PRD**: §5.2
- **권한**: 강사 (`userType=INSTRUCTOR`). 수강생은 403.

#### 요청

```http
POST /api/courses
X-User-Id: 1
Content-Type: application/json

{
  "title": "스프링 입문",
  "maxCapacity": 10,
  "price": 50000
}
```

| 필드 | 타입 | 제약 |
|------|------|------|
| `title` | string | 필수, 1~100자 |
| `maxCapacity` | int | 필수, > 0 |
| `price` | int | 필수, >= 0 |

#### 응답 (201 Created)

```json
{
  "id": 100,
  "title": "스프링 입문",
  "maxCapacity": 10,
  "price": 50000,
  "instructor": {
    "id": 1,
    "name": "김강사"
  },
  "enrollmentCount": 0,
  "createdAt": "2026-04-30T10:15:30Z"
}
```

#### 케이스 표

| HTTP | `code` | 발생 조건 | 시나리오 ID |
|------|--------|----------|-------------|
| 201 | — | 정상 등록 | `SC-COURSE-01` |
| 400 | `INVALID_REQUEST` | 필수 필드 누락 / 음수 정원·가격 | `SC-COURSE-02` |
| 401 | `UNAUTHORIZED` | `X-User-Id` 누락 | `SC-COURSE-03` |
| 403 | `FORBIDDEN` | 수강생이 등록 시도 | `SC-COURSE-04` |

#### 예제 — 수강생 권한 거부

```http
POST /api/courses
X-User-Id: 2          # userType=STUDENT
```

```json
HTTP/1.1 403 Forbidden

{
  "code": "FORBIDDEN",
  "message": "강사만 강의를 등록할 수 있습니다.",
  "details": null
}
```

---

### 4.3 `GET /api/courses` — 강의 목록 조회

#### 개요

- **목적**: 사용자가 수강 가능한 강의를 탐색할 수 있도록 정렬·페이지네이션된 강의 목록을 제공한다.
- **사용 시나리오**: 누구나 호출 가능. 메인 화면, 강의 검색 화면 등에서 사용.
- **관련 PRD**: §5.3.1
- **권한**: 누구나 (`X-User-Id` 헤더 불필요)

#### 요청

```http
GET /api/courses?page=0&size=20&sort=recent
```

| 파라미터 | 타입 | 기본값 | 허용 값 |
|---------|------|-------|--------|
| `page` | int | 0 | >= 0 |
| `size` | int | 20 | 1~100 |
| `sort` | string | `recent` | `recent` / `popular` / `rate` |

| `sort` 값 | 의미 | 기준 |
|-----------|------|------|
| `recent` | 최근 등록순 | `created_at DESC` |
| `popular` | 신청자 많은 순 | `enrollment_count DESC` |
| `rate` | 신청률 높은 순 | `enrollment_count / max_capacity DESC` |

#### 응답 (200 OK)

```json
{
  "content": [
    {
      "id": 100,
      "title": "스프링 입문",
      "price": 50000,
      "instructor": { "id": 1, "name": "김강사" },
      "enrollmentCount": 8,
      "maxCapacity": 10,
      "createdAt": "2026-04-30T10:15:30Z"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 153,
  "totalPages": 8
}
```

#### 케이스 표

| HTTP | `code` | 발생 조건 | 시나리오 ID |
|------|--------|----------|-------------|
| 200 | — | 정상 조회 | `SC-COURSE-LIST-01` |
| 200 | — | 결과 없음 (`content: []`) | `SC-COURSE-LIST-02` |
| 400 | `INVALID_PAGE_PARAMETER` | 음수 page / size 범위 초과 / 미지원 sort 값 | `SC-COURSE-LIST-03` |

#### 예제 — 정렬 파라미터 오류

```http
GET /api/courses?sort=unknown
```

```json
HTTP/1.1 400 Bad Request

{
  "code": "INVALID_PAGE_PARAMETER",
  "message": "지원하지 않는 정렬 옵션입니다.",
  "details": {
    "field": "sort",
    "allowed": ["recent", "popular", "rate"]
  }
}
```

---

### 4.4 `POST /api/enrollments` — 수강 신청

#### 개요

- **목적**: 수강생/강사가 한 번의 요청으로 다수의 강의를 선착순 신청한다.
- **사용 시나리오**: 로그인 회원이 강의 목록에서 1개 이상 선택해 신청. 인기 강의 폭주 시에도 정원 초과 없이 정확한 선착순 처리 보장.
- **관련 PRD**: §5.3.2
- **권한**: 로그인 회원 (수강생/강사 모두 가능)
- **동시성 보장**: 조건부 UPDATE + 멱등성 키 + DB 유니크 제약 3중 방어. [concurrency.md](./concurrency.md) 참조.

#### 요청

```http
POST /api/enrollments
X-User-Id: 2
Idempotency-Key: 2f3e4d5c-6b7a-8d9e-0f1a-2b3c4d5e6f7a    # 선택
Content-Type: application/json

{
  "courseIds": [100, 101, 102]
}
```

| 헤더/필드 | 타입 | 제약 |
|----------|------|------|
| `X-User-Id` | int | 필수 |
| `Idempotency-Key` | string | 선택, 1~300자 |
| `courseIds` | int[] | 필수, 1~50개, 중복 제거됨 |

#### 응답 (200 OK)

부분 성공/실패가 가능하므로 **HTTP 200 + 결과 배열**로 응답한다.

```json
{
  "results": [
    {
      "courseId": 100,
      "status": "SUCCESS",
      "enrollmentId": 5001,
      "enrolledAt": "2026-04-30T10:15:30Z"
    },
    {
      "courseId": 101,
      "status": "FAILED",
      "errorCode": "COURSE_FULL",
      "message": "정원이 초과되었습니다."
    },
    {
      "courseId": 102,
      "status": "FAILED",
      "errorCode": "DUPLICATE_ENROLLMENT",
      "message": "이미 신청한 강의입니다."
    }
  ],
  "summary": {
    "total": 3,
    "succeeded": 1,
    "failed": 2
  }
}
```

| `results[].status` | 의미 |
|--------------------|------|
| `SUCCESS` | 신청 완료. `enrollmentId`, `enrolledAt` 포함 |
| `FAILED` | 신청 실패. `errorCode`, `message` 포함 |

> **HTTP 207 Multi-Status 대안 검토**: WebDAV 외 일반 사용 빈도 낮고 클라이언트 호환성 부담. 200 + per-item status가 일반적 JSON API 관행에 부합하여 채택.

#### 케이스 표 — 요청 전체 단위

| HTTP | `code` | 발생 조건 | 시나리오 ID |
|------|--------|----------|-------------|
| 200 | — | 전체 성공 | `SC-ENROLL-01` |
| 200 | — | 부분 성공/실패 | `SC-ENROLL-PARTIAL-01` |
| 200 | — | 전체 실패 (모두 정원 초과 등) | `SC-ENROLL-02` |
| 200 | — | 멱등 재요청 — 저장된 응답 반환 | `SC-ENROLL-IDEMPOTENT-01` |
| 400 | `INVALID_REQUEST` | `courseIds` 누락 / 빈 배열 / 50개 초과 | `SC-ENROLL-03` |
| 400 | `INVALID_IDEMPOTENCY_KEY` | 멱등키 300자 초과 | `SC-ENROLL-IDEMPOTENT-04` |
| 401 | `UNAUTHORIZED` | `X-User-Id` 누락 | `SC-ENROLL-04` |
| 409 | `IDEMPOTENT_REQUEST_PROCESSING` | 동일 멱등키 처리 중 | `SC-ENROLL-IDEMPOTENT-03` |
| 422 | `IDEMPOTENT_REQUEST_MISMATCH` | 동일 멱등키 + 다른 본문 | `SC-ENROLL-IDEMPOTENT-02` |

#### 케이스 표 — 강의별 단위 (`results[].errorCode`)

| `errorCode` | 발생 조건 | 시나리오 ID |
|-------------|----------|-------------|
| `COURSE_FULL` | 정원 초과 | `SC-ENROLL-CONCURRENCY-01` |
| `DUPLICATE_ENROLLMENT` | 동일 강의 중복 신청 | `SC-ENROLL-CONCURRENCY-02` |
| `COURSE_NOT_FOUND` | 존재하지 않는 강의 ID | `SC-ENROLL-05` |

#### 처리 시퀀스 다이어그램

[rules/documentation.md §4](./rules/documentation.md)의 조건부 시퀀스 다이어그램 룰에 따라 본 API는 **시퀀스 다이어그램 필수** (멱등성 + 동시성 + 부분 성공/실패 분기 모두 해당).

```mermaid
sequenceDiagram
    participant C as 클라이언트
    participant Ctrl as Controller
    participant IK as Idempotency 저장소
    participant Svc as Enrollment Service
    participant DB as Course/Enrollment

    C->>Ctrl: POST /enrollments<br/>X-User-Id, Idempotency-Key, courseIds[]

    alt Idempotency-Key 헤더 존재
        Ctrl->>IK: 키 조회
        alt COMPLETED 이력 존재 + 본문 동일
            IK-->>Ctrl: 저장된 응답
            Ctrl-->>C: 200 (저장된 응답)
        else IN_PROGRESS (30초 이내)
            Ctrl-->>C: 409 IDEMPOTENT_REQUEST_PROCESSING
        else 본문 다름
            Ctrl-->>C: 422 IDEMPOTENT_REQUEST_MISMATCH
        else 이력 없음 또는 stale
            Ctrl->>IK: IN_PROGRESS 기록 (REQUIRES_NEW)
        end
    end

    loop 각 courseId
        Ctrl->>Svc: 신청 시도
        Svc->>DB: 조건부 UPDATE<br/>SET count=count+1<br/>WHERE id=? AND count<max
        alt 영향 행 = 1
            Svc->>DB: INSERT INTO enrollments
            alt UNIQUE 위반
                DB-->>Svc: DataIntegrityViolation
                Svc-->>Ctrl: FAILED (DUPLICATE_ENROLLMENT)
            else 정상
                DB-->>Svc: OK
                Svc-->>Ctrl: SUCCESS
            end
        else 영향 행 = 0
            Svc-->>Ctrl: FAILED (COURSE_FULL)
        end
    end

    Ctrl->>Ctrl: 결과 배열 + summary 조립

    alt Idempotency-Key 헤더 존재
        Ctrl->>IK: COMPLETED + 응답 저장 (REQUIRES_NEW)
    end

    Ctrl-->>C: 200 OK (results[])
```

#### 예제 — 멱등성 키 재요청 (저장된 응답 반환)

**1차 요청**:
```http
POST /api/enrollments
X-User-Id: 2
Idempotency-Key: abc-123

{ "courseIds": [100] }
```
→ 200 OK, `results: [{ courseId: 100, status: "SUCCESS", enrollmentId: 5001 }]`

**2차 요청 (따닥)**:
```http
POST /api/enrollments
X-User-Id: 2
Idempotency-Key: abc-123

{ "courseIds": [100] }
```
→ 200 OK, **1차와 완전히 동일한 응답** (DB 변경 없음, `enrollment_count` 증가 없음)

#### 예제 — 부분 성공/실패

```json
HTTP/1.1 200 OK

{
  "results": [
    { "courseId": 100, "status": "SUCCESS", "enrollmentId": 5001, "enrolledAt": "2026-04-30T10:15:30Z" },
    { "courseId": 101, "status": "FAILED", "errorCode": "COURSE_FULL", "message": "정원이 초과되었습니다." }
  ],
  "summary": { "total": 2, "succeeded": 1, "failed": 1 }
}
```

---

## 5. 시나리오 ↔ 명세 추적

본 문서의 모든 시나리오 ID는 [testing.md](./testing.md)에서 Gherkin으로 정의되며, 실제 테스트 메서드와 1:1 매핑된다.

| 시나리오 ID 접두사 | 도메인 |
|-------------------|--------|
| `SC-USER-XX` | 회원 |
| `SC-COURSE-XX` | 강의 등록 |
| `SC-COURSE-LIST-XX` | 강의 목록 조회 |
| `SC-ENROLL-XX` | 수강 신청 일반 |
| `SC-ENROLL-CONCURRENCY-XX` | 수강 신청 동시성 |
| `SC-ENROLL-IDEMPOTENT-XX` | 수강 신청 멱등성 |
| `SC-ENROLL-PARTIAL-XX` | 수강 신청 부분 성공/실패 |
