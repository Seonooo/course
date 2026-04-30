# Step 1 — 컨트롤러 어노테이션 최소화 + README/run.md 안내

> 자동 추출되지 않는 정보(도메인 의도·시나리오 ID·SoT 링크)만 어노테이션으로 보강. SoT는 `docs/api-spec.md` 유지.

## 의존 컨텍스트
- `docs/api-spec.md` §4.1~§4.4 — 각 API의 §X 번호와 시나리오 ID
- `docs/run.md` — 실행 절차 (Swagger 접속 안내 추가 위치)
- `README.md` — 프로젝트 개요 (Swagger UI 안내 추가)
- step0 결과: 의존성·접속 가능 상태

## 작업

### 1. 컨트롤러 어노테이션 — 최소화 원칙

각 컨트롤러 클래스 + 메서드에 다음 정도만:
- `@Tag(name = "...", description = "...상세: docs/api-spec.md §X")`
- `@Operation(summary = "한 줄 요약")`

**금지**:
- `@ApiResponse` 다중 (HTTP 케이스마다 명시) — 카탈로그가 SoT, 어노테이션은 보조
- `@Schema` 상세 description (Bean Validation으로 충분)
- 응답 예제 JSON (api-spec.md 예제로 충분, drift 위험)

#### `UserController`

```java
@Tag(name = "User", description = "회원 가입. 상세 명세: docs/api-spec.md §4.1")
@RestController
@RequestMapping("/api/users")
public class UserController {

  @Operation(summary = "회원 가입")
  @PostMapping
  public ResponseEntity<UserResponse> signUp(@Valid @RequestBody SignUpRequest request) { ... }
}
```

#### `CourseController`

```java
@Tag(name = "Course", description = "강의 등록 및 목록 조회. 상세 명세: docs/api-spec.md §4.2~§4.3")
@RestController
@RequestMapping("/api/courses")
public class CourseController {

  @Operation(summary = "강의 등록 (강사 전용)")
  @PostMapping
  public ResponseEntity<CourseResponse> create(...) { ... }

  @Operation(summary = "강의 목록 조회 (페이지네이션·정렬)")
  @GetMapping
  public PageResponse<CourseListItem> list(...) { ... }
}
```

#### `EnrollmentController`

```java
@Tag(name = "Enrollment", description = "다수 강의 선착순 수강 신청. 동시성·멱등성 정책: docs/concurrency.md. 상세 명세: docs/api-spec.md §4.4")
@RestController
@RequestMapping("/api/enrollments")
public class EnrollmentController {

  @Operation(summary = "수강 신청 (다수 강의)")
  @PostMapping
  public ResponseEntity<MultiEnrollmentResponse> enroll(...) { ... }
}
```

### 2. `README.md` 갱신

기존 README의 "실행 방법" 섹션 또는 "API" 섹션에 추가:

```markdown
## API 문서

- **상세 명세 (SoT)**: [docs/api-spec.md](./docs/api-spec.md) — 케이스 표·시나리오 ID·예제 포함
- **라이브 테스트**: 애플리케이션 실행 후 [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html)
  - 자동 추출된 OpenAPI 3.0 스펙 기반
  - 즉석 cURL 없이 API 호출 가능
  - **표시 정보가 부족하면 docs/api-spec.md를 참조하세요** (Swagger는 보조 도구, SoT는 마크다운 명세)
```

### 3. `docs/run.md` 갱신

기존 실행 절차에 Swagger 안내 추가 (적절한 위치 — 보통 "애플리케이션 실행 후 확인" 섹션):

```markdown
### Swagger UI 접속

애플리케이션 기동 후 다음 경로에서 라이브 테스트 가능:

| 경로 | 설명 |
|------|------|
| `/swagger-ui.html` | 브라우저 UI |
| `/v3/api-docs` | OpenAPI 3.0 JSON |

> Swagger UI는 라이브 테스트 surface로만 제공된다. **API 명세의 단일 출처(SoT)는 [api-spec.md](./api-spec.md)** 이며, Swagger UI는 자동 추출 정보 + 최소 어노테이션으로 동작한다. 시나리오 ID·동시성/멱등성 정책 등 상세는 모두 마크다운 docs를 참조한다.
```

### 4. 회귀 테스트 확인

어노테이션 추가는 컴파일 영향만 — 기능 변경 없음. 다만 다음 확인:
- `./gradlew test` 전체 통과
- `./gradlew bootRun` 후 `http://localhost:8080/v3/api-docs`에 `tags`, `summary`가 채워진 것 확인

## AC

```bash
./gradlew build
./gradlew test  # 회귀
./gradlew bootRun  # 수동 확인
```

수동 검증:
1. `http://localhost:8080/swagger-ui.html` 접속 → 3개 Tag (User/Course/Enrollment) 알파벳순 표시
2. 각 API에 한 줄 summary 표시
3. 각 Tag description에 `docs/api-spec.md §X` 링크 노출
4. `curl http://localhost:8080/v3/api-docs | jq '.tags'` → 3개 태그 확인

회귀: `./gradlew test` 모든 시나리오 통과.

## 검증 절차

1. `./gradlew build`
2. `./gradlew test`
3. `./gradlew bootRun`
4. 위 수동 검증 1~4 수행
5. README/run.md의 Swagger 안내 부분이 실제 동작과 일치하는지 cross-check
