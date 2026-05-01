# Step 5 — Common HTTP 핸들러 (Content-Type 415·Malformed JSON 400)

> 결정 ⑨ `INVALID_REQUEST`를 HTTP 400/415 양쪽 적용 + `details.reason` 힌트 (`UNSUPPORTED_MEDIA_TYPE` / `MALFORMED_BODY` / `EMPTY_BODY`).

## 의존 컨텍스트
- `docs/api-spec.md` §3 에러 코드 카탈로그 — `INVALID_REQUEST` HTTP 400/415 확장
- `docs/api-spec.md` §2.5 검증 실패 응답
- `docs/testing.md` §13 Common Feature (`SC-COMMON-CONTENT-TYPE-01`, `SC-COMMON-MALFORMED-01`)
- 기존 코드: `GlobalExceptionHandler` (step8에서 `HttpMessageNotReadable` 4xx 매핑 일부 반영)

## 작업

### 1. `GlobalExceptionHandler` — 핸들러 분기

`com.example.course.common.exception.GlobalExceptionHandler`:

#### Content-Type 미지원 → 415 + `UNSUPPORTED_MEDIA_TYPE`

```java
@ExceptionHandler(HttpMediaTypeNotSupportedException.class)
public ResponseEntity<ErrorResponse> handleUnsupportedMediaType(HttpMediaTypeNotSupportedException e) {
    Map<String, Object> details = Map.of(
        "reason", "UNSUPPORTED_MEDIA_TYPE",
        "supported", List.of("application/json")
    );
    return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
        .body(new ErrorResponse("INVALID_REQUEST", "지원하지 않는 Content-Type입니다.", details));
}
```

#### Malformed JSON / 빈 body → 400 + `MALFORMED_BODY` 또는 `EMPTY_BODY`

```java
@ExceptionHandler(HttpMessageNotReadableException.class)
public ResponseEntity<ErrorResponse> handleNotReadable(HttpMessageNotReadableException e) {
    String reason = isEmpty(e) ? "EMPTY_BODY" : "MALFORMED_BODY";
    String message = "EMPTY_BODY".equals(reason) ? "요청 본문이 비어있습니다." : "요청 본문을 파싱할 수 없습니다.";
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(new ErrorResponse("INVALID_REQUEST", message, Map.of("reason", reason)));
}

private boolean isEmpty(HttpMessageNotReadableException e) {
    String msg = e.getMessage();
    return msg != null && (msg.contains("Required request body is missing")
                        || msg.contains("No content to map"));
}
```

> step8에서 일부 매핑이 이미 들어가 있을 수 있음 — 기존 코드를 확인하고 중복/충돌 없이 통합.

### 2. `ErrorResponse` `details` 필드 일관

`com.example.course.common.exception.ErrorResponse`:

```java
public record ErrorResponse(String code, String message, Object details) {
  // details는 Map<String, Object> 또는 null. JsonInclude(NON_NULL)로 누락 시 직렬화 생략
}
```

- 이미 step1(`UnauthorizedException`)에서 `details` 필드를 사용하므로, 동일 구조로 일관.
- `JsonInclude(NON_NULL)` 적용 확인 (없으면 추가).

### 3. 테스트 추가

#### `HttpRequestValidationTest` (`@WebMvcTest` 또는 통합)

신규 클래스. `/api/users` 엔드포인트를 대표로 검증 (다른 POST API도 spot check).

##### `request_미지원_Content_Type_415` (`SC-COMMON-CONTENT-TYPE-01`)
- Parameterized:
  - `Content-Type` 누락 (`MockMvc`에서 헤더 안 붙임) → 415 + `reason: UNSUPPORTED_MEDIA_TYPE`
  - `Content-Type: text/plain` → 415
  - `Content-Type: application/xml` → 415

##### `request_본문_파싱_실패_400` (`SC-COMMON-MALFORMED-01`)
- Parameterized:
  - 빈 본문 (`""`) → 400 + `reason: EMPTY_BODY`
  - `{ "name": "홍` (불완전 JSON) → 400 + `reason: MALFORMED_BODY`
  - `{ name: 홍길동 }` (따옴표 없음) → 400 + `reason: MALFORMED_BODY`
  - `not-a-json` (비-JSON) → 400 + `reason: MALFORMED_BODY`

#### 통합 테스트 spot check
- `/api/courses`, `/api/enrollments`도 동일 동작 1~2개 케이스만 검증 (별도 테스트 클래스 또는 기존 IntegrationTest에 한 메서드씩 추가).

### 4. 시나리오 ↔ 테스트 매핑

`docs/testing.md` §14.2 매핑 표가 이미 갱신되어 있음:
- `SC-COMMON-CONTENT-TYPE-01` → `HttpRequestValidationTest.request_미지원_Content_Type_415`
- `SC-COMMON-MALFORMED-01` → `HttpRequestValidationTest.request_본문_파싱_실패_400`

> 본 step에서 클래스/메서드명을 매핑 표와 일치하게 작성.

## AC

```bash
./gradlew build
./gradlew test --tests "*HttpRequestValidation*"
./gradlew test --tests "*GlobalException*"
./gradlew test  # 전체 회귀
```

시나리오 통과:
- `SC-COMMON-CONTENT-TYPE-01` (3 케이스)
- `SC-COMMON-MALFORMED-01` (4 케이스)

회귀: `course-mvp-backend` + `decision-followup/step0~4` 모두 통과.

## 검증 절차

1. `./gradlew build`
2. `./gradlew test`
3. (선택) cURL:
   ```bash
   # Content-Type 누락 → 415
   curl -i -X POST http://localhost:8080/api/users \
     -d '{"name":"홍길동","email":"a@b.co","phone":"010-1234-5678","password":"Pass12","userType":"STUDENT"}'
   # → 415, details.reason: UNSUPPORTED_MEDIA_TYPE

   # Malformed JSON → 400
   curl -i -X POST http://localhost:8080/api/users \
     -H "Content-Type: application/json" \
     -d '{ "name": "홍'
   # → 400, details.reason: MALFORMED_BODY

   # 빈 body → 400
   curl -i -X POST http://localhost:8080/api/users \
     -H "Content-Type: application/json"
   # → 400, details.reason: EMPTY_BODY
   ```
