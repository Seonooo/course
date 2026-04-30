# 데이터 모델 (ERD)

> 강의 플랫폼의 테이블 정의·제약·인덱스 명세.
> 동시성/멱등성 관련 컬럼의 사유는 [concurrency.md](./concurrency.md), 사용 흐름은 [api-spec.md](./api-spec.md) 참조.

---

## 1. 엔티티 다이어그램

```mermaid
erDiagram
    USERS ||--o{ COURSES : "instructs (1:N)"
    USERS ||--o{ ENROLLMENTS : "enrolls (1:N)"
    COURSES ||--o{ ENROLLMENTS : "enrolled by (1:N)"
    USERS ||--o{ IDEMPOTENCY_KEYS : "owns (1:N)"

    USERS {
        BIGINT id PK
        VARCHAR(50) name
        VARCHAR(255) email UK
        VARCHAR(20) phone
        VARCHAR(255) password_hash
        VARCHAR(20) user_type "STUDENT|INSTRUCTOR"
        TIMESTAMP created_at
    }

    COURSES {
        BIGINT id PK
        VARCHAR(100) title
        INT max_capacity
        INT price
        INT enrollment_count "비정규화 카운터"
        BIGINT instructor_id FK
        TIMESTAMP created_at
    }

    ENROLLMENTS {
        BIGINT id PK
        BIGINT user_id FK
        BIGINT course_id FK
        TIMESTAMP enrolled_at
    }

    IDEMPOTENCY_KEYS {
        BIGINT id PK
        BIGINT user_id FK
        VARCHAR(300) idempotency_key
        VARCHAR(255) request_url
        VARCHAR(10) http_method
        VARCHAR(64) request_hash "SHA-256"
        VARCHAR(20) status "IN_PROGRESS|COMPLETED"
        INT response_status
        VARCHAR(16000) response_body
        TIMESTAMP created_at
        TIMESTAMP completed_at
    }
```

---

## 2. 테이블 명세

### 2.1 `users` — 회원

| 컬럼 | 타입 | 제약 | 설명 |
|------|------|------|------|
| `id` | BIGINT | PK, AUTO_INCREMENT | |
| `name` | VARCHAR(50) | NOT NULL | 회원 이름 |
| `email` | VARCHAR(255) | NOT NULL, UNIQUE | 회원 이메일 — 시스템 전체 유일 |
| `phone` | VARCHAR(20) | NOT NULL | 휴대폰 번호 |
| `password_hash` | VARCHAR(255) | NOT NULL | BCrypt 해시 (PRD §5.1) |
| `user_type` | VARCHAR(20) | NOT NULL | `STUDENT` 또는 `INSTRUCTOR` |
| `created_at` | TIMESTAMP | NOT NULL, DEFAULT NOW() | |

**인덱스**:
- `UNIQUE INDEX (email)` — 가입 시 중복 검증, PRD §6.2 이메일 유일성

---

### 2.2 `courses` — 강의

| 컬럼 | 타입 | 제약 | 설명 |
|------|------|------|------|
| `id` | BIGINT | PK, AUTO_INCREMENT | |
| `title` | VARCHAR(100) | NOT NULL | 강의명 |
| `max_capacity` | INT | NOT NULL, CHECK > 0 | 정원 |
| `price` | INT | NOT NULL, CHECK >= 0 | 가격 (원) |
| `enrollment_count` | INT | NOT NULL, DEFAULT 0 | **비정규화 카운터** — 정렬·정원 검증에 사용. [concurrency.md §2](./concurrency.md) 참조 |
| `instructor_id` | BIGINT | NOT NULL, FK → users.id | 강사 회원 ID |
| `created_at` | TIMESTAMP | NOT NULL, DEFAULT NOW() | |

**인덱스**:
- `INDEX (created_at DESC)` — 최근 등록순 정렬
- `INDEX (enrollment_count DESC)` — 신청자 많은 순 정렬
- `INDEX (instructor_id)` — 강사별 강의 조회

**왜 `enrollment_count`가 비정규화 컬럼인가**:
- 매번 `COUNT(enrollments)`로 계산 시 정렬 쿼리가 O(N) 스캔 → 부하.
- "신청자 많은 순", "신청률 높은 순" 정렬은 본 컬럼의 인덱스로 O(log N).
- 신청 시 조건부 UPDATE로 원자적 증가 → 카운터·실제 신청 레코드 일관성 보장. [concurrency.md §2.2, §6](./concurrency.md) 참조.

**신청률 정렬**:
- `enrollment_count / max_capacity` 식을 ORDER BY에 직접 사용 (계산 컬럼 인덱스는 MVP 미적용).
- 운영 확장 시 generated column 또는 정렬 전용 컬럼 검토.

---

### 2.3 `enrollments` — 수강 신청

| 컬럼 | 타입 | 제약 | 설명 |
|------|------|------|------|
| `id` | BIGINT | PK, AUTO_INCREMENT | |
| `user_id` | BIGINT | NOT NULL, FK → users.id | 신청자 |
| `course_id` | BIGINT | NOT NULL, FK → courses.id | 강의 |
| `enrolled_at` | TIMESTAMP | NOT NULL, DEFAULT NOW() | 신청 시각 |

**인덱스**:
- `UNIQUE INDEX (user_id, course_id)` — **중복 신청 방어 안전망**. [concurrency.md §4](./concurrency.md) 참조
- `INDEX (course_id)` — 강의별 신청자 조회
- `INDEX (user_id)` — 회원별 신청 내역 조회

**`UNIQUE (user_id, course_id)`의 역할**:
- 멱등성 키와 **독립된** 방어 계층.
- 멱등성 키 미사용 클라이언트 / 만료 후 재요청 / 다른 단말 동시 요청 등을 모두 차단.
- 위반 시 `DataIntegrityViolationException` → `409 DUPLICATE_ENROLLMENT`.

---

### 2.4 `idempotency_keys` — 멱등성 키

| 컬럼 | 타입 | 제약 | 설명 |
|------|------|------|------|
| `id` | BIGINT | PK, AUTO_INCREMENT | |
| `user_id` | BIGINT | NOT NULL, FK → users.id | 키 소유자 |
| `idempotency_key` | VARCHAR(300) | NOT NULL | 클라이언트 제공 키 |
| `request_url` | VARCHAR(255) | NOT NULL | 요청 URL (식별 조합) |
| `http_method` | VARCHAR(10) | NOT NULL | 요청 메서드 (식별 조합) |
| `request_hash` | VARCHAR(64) | NOT NULL | 요청 본문 SHA-256 |
| `status` | VARCHAR(20) | NOT NULL | `IN_PROGRESS` 또는 `COMPLETED` |
| `response_status` | INT | NULL | HTTP 상태 코드 (COMPLETED 시 채움) |
| `response_body` | VARCHAR(16000) | NULL | **16KB 상한.** 정상 50개 응답 약 2배 여유. 초과 응답은 캐시 미적용. [concurrency.md §3.5](./concurrency.md) 참조 |
| `created_at` | TIMESTAMP | NOT NULL, DEFAULT NOW() | 키 최초 등록 시각 |
| `completed_at` | TIMESTAMP | NULL | 완료 시각 |

**인덱스**:
- `UNIQUE INDEX (user_id, idempotency_key, request_url, http_method)` — 식별 조합. [concurrency.md §3.1](./concurrency.md) 참조
- `INDEX (created_at)` — 만료 정리 쿼리(`DELETE WHERE created_at < ...`) 풀 스캔 방지

**컬럼 결정 사유 요약**:
- `request_hash` (해시만 저장): 본문 통째 저장은 저장 공간 폭증. 비교는 해시로 충분.
- `response_body VARCHAR(16000)`: TEXT 무제한은 행 크기 폭증 위험. 정상 50개 응답이 약 6~8KB이므로 약 2배 여유로 16KB 채택. 초과는 캐시 미적용 정책으로 처리.
- `status` ENUM 대신 VARCHAR: H2/RDB 호환성 + 향후 상태 추가 시 마이그레이션 부담 최소화.

---

## 3. 핵심 제약 요약

| 제약 | 위치 | 목적 | 관련 PRD |
|------|------|------|---------|
| `users.email` UNIQUE | `users` | 이메일 유일성 | §6.2 |
| `enrollments (user_id, course_id)` UNIQUE | `enrollments` | 동일 강의 중복 신청 방지 | §6.2 |
| `courses.max_capacity` CHECK > 0 | `courses` | 정원 양의 정수 | §5.2 |
| `courses.price` CHECK >= 0 | `courses` | 가격 0 이상 | §5.2 |
| `idempotency_keys (user_id, key, url, method)` UNIQUE | `idempotency_keys` | 멱등성 키 식별 조합 | (운영 정책) |

---

## 4. 동시성 영향 컬럼 — 사유 정리

[rules/documentation.md §6](./rules/documentation.md)의 동시성 컬럼 사유 명시 룰에 따라 정리.

| 컬럼 | 사유 | 참조 |
|------|------|------|
| `courses.enrollment_count` | 정렬 성능을 위한 비정규화 + 조건부 UPDATE 대상 | [concurrency.md §2.2](./concurrency.md) |
| `enrollments (user_id, course_id)` UNIQUE | 중복 신청 방어 안전망 | [concurrency.md §4](./concurrency.md) |
| `idempotency_keys.status` | 처리 중 / 완료 분기. IN_PROGRESS 30초 타임아웃 | [concurrency.md §3.4](./concurrency.md) |
| `idempotency_keys.created_at` | TTL 1일 만료 판정 + 배치 정리 | [concurrency.md §3.5](./concurrency.md) |

---

## 5. 정렬 인덱스 결정

PRD §5.3.1의 3가지 정렬 옵션과 인덱스 매핑.

| 정렬 옵션 | ORDER BY 절 | 사용 인덱스 |
|----------|-------------|-------------|
| 최근 등록순 | `created_at DESC` | `INDEX (created_at DESC)` |
| 신청자 많은 순 | `enrollment_count DESC` | `INDEX (enrollment_count DESC)` |
| 신청률 높은 순 | `(enrollment_count * 1.0 / max_capacity) DESC` | 풀 스캔 (MVP 허용) |

**신청률 정렬에 인덱스 미적용 사유**:
- H2의 함수 인덱스 / generated column 지원이 제한적.
- MVP 데이터 규모(수백 건)에서는 풀 스캔도 허용 범위.
- 운영 확장 시: `enrollment_rate` generated column + 인덱스 추가.

---

## 6. 향후 확장 시 변경 지점

| 항목 | MVP 현재 | 운영 확장 시 |
|------|---------|--------------|
| 멱등키 저장소 | RDB (`idempotency_keys` 테이블) | Redis 또는 전용 KV 저장소 (TTL 자동 만료) |
| `response_body` 저장 | VARCHAR(16000) | 압축 저장 (gzip) 또는 별도 객체 저장소 |
| `enrollment_count` | 단일 행 비정규화 | 분산 환경 시 이벤트 기반 카운터 또는 Redis 캐시 |
| 신청률 정렬 | 풀 스캔 | generated column + 인덱스 |
| 만료 레코드 정리 | `@Scheduled` 배치 | 파티셔닝 + 일별 DROP |

[concurrency.md §8](./concurrency.md)의 동시성 향후 확장과 함께 검토.

---

## 7. 샘플 데이터

평가/검증 편의를 위한 초기 데이터 예시 (선택).

```sql
INSERT INTO users (name, email, phone, password_hash, user_type) VALUES
  ('김강사', 'inst1@example.com', '010-1111-1111', '$2a$10$...', 'INSTRUCTOR'),
  ('이수강', 'stu1@example.com',  '010-2222-2222', '$2a$10$...', 'STUDENT');

INSERT INTO courses (title, max_capacity, price, instructor_id) VALUES
  ('스프링 입문',     10, 50000, 1),
  ('JPA 마스터하기',  20, 80000, 1);
```

> 운영 실행 절차 및 H2 콘솔 접속은 [run.md](./run.md) 참조.
