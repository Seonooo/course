# Step 4 — Idempotency 응답 본문 16KB 상향

> 결정 ⑥ `response_body` 상한 8KB → 16KB. 50개 정상 응답 약 2배 여유.

## 의존 컨텍스트
- `docs/concurrency.md` §3.5 응답 본문 크기 상한 — 16KB + 캐시 미적용 시 R3 방어 사유
- `docs/erd.md` §2.4 `idempotency_keys.response_body VARCHAR(16000)`
- `docs/api-spec.md` §2.3 — 16KB 초과 캐시 미적용 명시
- `docs/testing.md` §12.7 (`SC-ENROLL-IDEMPOTENT-LARGE-01` 신설)
- 기존 코드: `IdempotencyKeyEntity:60` (`length = 8000`), `IdempotencyPolicy:8` (`8 * 1024`), `IdempotencyService:68` (검증)

## 작업

### 1. `IdempotencyPolicy` 상수

`com.example.course.common.idempotency.IdempotencyPolicy`:

```java
public static final int RESPONSE_BODY_MAX_BYTES = 16 * 1024;  // 16KB. 50개 정상 응답 약 2배 여유
```

### 2. `IdempotencyKeyEntity` 컬럼 길이

`com.example.course.common.idempotency.IdempotencyKeyEntity`:

```java
@Column(name = "response_body", length = 16000)
private String responseBody;
```

> H2/MySQL VARCHAR(16000)은 단일 행 저장 가능 영역. TEXT 페이지 분리 경계는 보통 더 큼.

### 3. `IdempotencyService` 검증 로직

기존 `IdempotencyService:68`이 `RESPONSE_BODY_MAX_BYTES` 상수를 참조하므로 자동 반영. 추가 변경 없음. 다만 다음 동작 확인:

- 16KB 초과 응답: `markCompleted` 대신 IN_PROGRESS 레코드 삭제 (캐시 미적용)
- 다음 동일 키 요청: 신규 `Proceed`로 처리

### 4. 테스트 추가

#### `IdempotencyServiceTest` (`@SpringBootTest`)
- 기존 "8KB 초과 미캐시" 테스트의 임계값을 16KB로 갱신 (테스트 입력 응답 본문 길이 16001 byte)
- 정상 16KB 이내 → 캐시 적용 확인 (16000 byte 통과)

#### `EnrollmentIdempotencyTest` (`@SpringBootTest`)
- 신설 `enroll_응답_16KB_초과_캐시_미적용_R3_방어` (`SC-ENROLL-IDEMPOTENT-LARGE-01`)
  - **재현 전략 옵션**:
    - **A. 테스트 환경에서 응답 message 길이 확장**: `MultiEnrollmentResponse`에 길이 큰 message를 인위적으로 채우는 테스트 전용 헬퍼. 50개 SUCCESS + 16KB 초과 message 보정.
    - **B. `RESPONSE_BODY_MAX_BYTES`를 테스트에서 작은 값(예: 1KB)로 오버라이드** + `@DynamicPropertySource` 또는 `@TestPropertySource`. 정상 응답이 1KB 초과면 캐시 미적용 검증. 가장 단순.
  - **추천**: B — 정책 상수를 `@ConfigurationProperties`로 마이그레이션하는 게 정합. 다만 그 작업은 본 step OOS. 차선으로 `IdempotencyPolicy` static 상수를 그대로 두고, 테스트에서 reflection으로 임시 변경 또는 별도 service mock으로 검증.
  - **합의**: 본 step에서는 옵션 A로 진행 — message 길이 16KB 채워서 실제 정책 임계값 검증. 단 테스트 헬퍼는 `EnrollmentIdempotencyTest` 내부 private 메서드로 한정.
  - 흐름:
    1. Given: 50개 강의, 1차 요청 `Idempotency-Key="big-key"`, 응답 16KB 초과 (헬퍼로 인위 padding)
    2. 1차 응답이 정상 처리되어 50개 enrollment_count +1
    3. DB 검증: `idempotency_keys.response_body IS NULL`
    4. When: 동일 키·본문으로 2차 요청
    5. Then: 200, 모든 results FAILED + DUPLICATE_ENROLLMENT (R3 방어)
    6. enrollment_count 추가 증가 없음

> ⚠️ 옵션 A로 가면 `MultiEnrollmentResponse` 또는 `EnrollmentResultItem`의 message 필드 길이 검증이 필요. message 길이 제약이 없다면 헬퍼로 padding 가능.

## AC

```bash
./gradlew build
./gradlew test --tests "*Idempotency*"
./gradlew test  # 전체 회귀
```

시나리오 통과:
- `SC-ENROLL-IDEMPOTENT-LARGE-01` (16KB 초과 캐시 미적용 + R3 방어)

회귀: 기존 `SC-ENROLL-IDEMPOTENT-01~06` 모두 통과 (16KB 상향이 정상 동작에 영향 없음).

## 검증 절차

1. `./gradlew build`
2. `./gradlew test`
3. (선택) H2 콘솔 또는 cURL 검증 — 16KB 초과 응답이 캐시되지 않는지:
   ```sql
   SELECT id, response_status, LENGTH(response_body) FROM idempotency_keys ORDER BY id DESC LIMIT 5;
   ```
   16KB 초과 케이스에서 `response_body IS NULL` 또는 row 자체가 없어야 함.
