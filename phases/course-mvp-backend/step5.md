# Step 5 — Enrollment 다중 신청: 부분 성공/실패 응답

## 의존 컨텍스트
- `docs/api-spec.md` §4.4 (응답 형식 — results[] + summary)
- `docs/concurrency.md` §5.2 (강의별 독립 트랜잭션)
- `docs/testing.md` §12.2~12.4 (`SC-ENROLL-01, 02, PARTIAL-01`, 등)

> step4에서 단일 신청 인프라와 응답 형식이 이미 구축되었다. 본 step은 **다중 강의 시나리오의 정확성 검증**과 **응답 구조 정밀 매칭**에 집중한다.

## 작업

### 코드 보강 (필요 시)

step4의 구현이 다중 케이스에서 다음을 만족하지 않는다면 보강한다.

- **결과 순서 보장**: `results[]`는 요청 `courseIds` 순서와 동일한 순서로 반환되어야 함.
- **summary 정확성**: `total = courseIds.size()`, `succeeded = SUCCESS 개수`, `failed = FAILED 개수`. 동일 ID 중복 입력은 정책 결정 필요 (아래).
- **중복 ID 입력 정책**: 같은 `courseId`가 배열에 중복으로 들어온 경우.
  - **채택안**: 요청 단계에서 중복 제거 (`new LinkedHashSet<>(courseIds)`로 첫 등장 순서 유지) 후 처리. → 요청자 의도 보호
  - 대안: 그대로 처리 — 두 번째는 항상 `DUPLICATE_ENROLLMENT` 실패. → 응답 노이즈
  - 사유: API 사용자 실수 방지. 명시적으로 `EnrollmentRequest`에서 중복 제거 후 Service 호출.

### 응답 직렬화 검증

- `EnrollmentItemResponse`의 nullable 필드(`enrollmentId`, `enrolledAt`, `errorCode`, `message`)는
  - SUCCESS인 경우 `errorCode`/`message`는 직렬화 시 제외 (Jackson `@JsonInclude(NON_NULL)`)
  - FAILED인 경우 `enrollmentId`/`enrolledAt` 제외
- 응답 예시는 [api-spec.md §4.4](../../docs/api-spec.md)와 정확히 일치해야 함.

### 트랜잭션 격리 검증

- 강의 A는 정원 여유, 강의 B는 정원 가득. `[A, B]` 신청 시:
  - A의 카운터 +1 (커밋됨)
  - B는 카운터 변경 없음
  - **B의 실패가 A의 성공에 영향 없음** (REQUIRES_NEW로 분리되었으므로)
- 강의 A의 카운터 +1 직후 시스템 크래시를 가정해도 A는 영구 반영 (commit 완료).

### 테스트

다음 통합 테스트 클래스에 시나리오 추가:

- **`EnrollmentMultiIntegrationTest`** (`@SpringBootTest`)
  - `SC-ENROLL-01` 다수 강의 전체 성공 (3개 모두 정원 여유)
    - 검증: `results.length=3`, 모두 `SUCCESS`, `summary={total:3, succeeded:3, failed:0}`
  - `SC-ENROLL-02` 모두 정원 초과
    - 검증: 모두 `COURSE_FULL`, 카운터 변화 0
  - `SC-ENROLL-05` 존재하지 않는 강의 ID 포함
    - `[100(존재), 999(없음)]` → 100=SUCCESS, 999=COURSE_NOT_FOUND
- **`EnrollmentPartialIntegrationTest`** (`@SpringBootTest`)
  - `SC-ENROLL-PARTIAL-01` 부분 성공/실패
    - `[A(여유), B(정원초과), C(중복신청)]` → SUCCESS / COURSE_FULL / DUPLICATE_ENROLLMENT
    - **응답 순서가 요청 순서와 일치** 확인
    - A의 카운터만 +1, B·C 변화 0
    - summary `{total:3, succeeded:1, failed:2}`
  - 중복 입력 정책 검증: `[A, A]` → 응답 길이 1 (사전 중복 제거)

### 회귀 테스트

step4의 모든 단일 케이스 시나리오는 **여전히 통과**해야 함. 다중 처리 추가가 단일 동작을 깨뜨리지 않았는지 확인.

## AC

```bash
./gradlew build
./gradlew test --tests "*EnrollmentMulti*" --tests "*EnrollmentPartial*"
./gradlew test  # 전체 회귀
```

다음 시나리오 통과:
- `SC-ENROLL-01` 다수 강의 전체 성공
- `SC-ENROLL-02` 모두 정원 초과
- `SC-ENROLL-05` 존재하지 않는 강의 부분 실패
- `SC-ENROLL-PARTIAL-01` 부분 성공/실패 + 응답 구조 + 순서 보장

기존 step1~step4 모든 시나리오 회귀 통과.

## 검증 절차
1. `./gradlew build`
2. `./gradlew test`
3. (선택) bootRun 후 부분 성공/실패 수동 검증:
   ```bash
   # 강의 1은 정원 여유, 강의 2는 정원 가득 가정
   curl -X POST http://localhost:8080/api/enrollments \
     -H "Content-Type: application/json" -H "X-User-Id: 2" \
     -d '{"courseIds":[1,2]}' | jq
   ```
   응답 results 순서 = 요청 courseIds 순서, summary 정확성 확인.
