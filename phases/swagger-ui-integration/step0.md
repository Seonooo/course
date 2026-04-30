# Step 0 — springdoc-openapi 의존성 + 라이브 접속 확인

> 어노테이션 없이도 Spring 컨트롤러 시그니처 + Bean Validation 정보로 자동 추출되는 베이스라인 확보. step1에서 어노테이션 보강.

## 의존 컨텍스트
- `docs/api-spec.md` — SoT 유지 (Swagger는 라이브 테스트 surface 역할)
- `docs/run.md` (step1에서 갱신 예정)
- `build.gradle.kts` — 의존성 추가 위치

## 작업

### 1. 의존성 추가 — `build.gradle.kts`

```kotlin
dependencies {
    // 기존 의존성...
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:2.6.0")
}
```

> 버전: Spring Boot 3.5.x 호환 최신 (2.6.x 계열). `spring-boot-starter-validation`은 이미 도입되어 있어 추가 불필요.

### 2. `application.yml` — 경로·기본 설정

`src/main/resources/application.yml`:

```yaml
springdoc:
  api-docs:
    path: /v3/api-docs
  swagger-ui:
    path: /swagger-ui.html
    operations-sorter: method
    tags-sorter: alpha
  default-produces-media-type: application/json
  default-consumes-media-type: application/json
```

- `operations-sorter: method`: HTTP 메서드 알파벳순 (GET → POST 순서로 안정 표시)
- `tags-sorter: alpha`: 태그 알파벳순 (도메인별 정렬)

### 3. (옵션) `OpenApiConfig` — 전역 메타데이터

`com.example.course.common.config.OpenApiConfig`:

```java
@Configuration
public class OpenApiConfig {

  @Bean
  public OpenAPI courseOpenApi() {
    return new OpenAPI()
        .info(new Info()
            .title("강의 플랫폼 API")
            .description("MVP 평가 과제. 상세 명세는 docs/api-spec.md를 참조하세요. " +
                         "Swagger UI는 라이브 테스트용으로만 제공됩니다.")
            .version("1.0.0"));
  }
}
```

> 본 빈은 어노테이션 없이도 도메인 구분에 도움. step1에서 `@Tag`를 추가해도 본 빈의 메타데이터는 유지.

### 4. 라이브 접속 검증

빌드/실행 후 다음 URL 200 응답 확인:
- `http://localhost:8080/swagger-ui.html` → Swagger UI 페이지 로딩
- `http://localhost:8080/v3/api-docs` → OpenAPI 3.0 JSON 스펙 응답

자동 추출 결과 확인:
- 4개 API (`POST /api/users`, `POST /api/courses`, `GET /api/courses`, `POST /api/enrollments`) 모두 표시
- Bean Validation 어노테이션(`@Size`, `@Email`, `@Positive`, `@NotNull`)이 schema에 자동 반영
- 각 API에서 "Try it out" 가능

> 어노테이션 없는 베이스라인이라 description은 빈약. step1에서 `@Tag(description = "...docs/api-spec.md §X")` 추가.

### 5. 보안 설정 (해당 시)

`SecurityFilterChain`이 있다면 Swagger 경로 허용:

```java
http.authorizeHttpRequests(auth -> auth
    .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
    .anyRequest().authenticated()
);
```

> MVP에서는 별도 SecurityFilterChain 없을 가능성 높음. 있는 경우만 적용.

## AC

```bash
./gradlew build
./gradlew bootRun  # 별도 터미널 또는 백그라운드
```

수동 검증:
1. `curl -I http://localhost:8080/swagger-ui.html` → `200 OK` 또는 `302` (`/swagger-ui/index.html`로 리다이렉트)
2. `curl http://localhost:8080/v3/api-docs | jq '.paths | keys'` → `["/api/courses", "/api/enrollments", "/api/users"]` 같은 결과
3. 브라우저로 `http://localhost:8080/swagger-ui.html` 접속 → 4개 API 자동 표시 확인

회귀: 기존 모든 테스트 통과 (`./gradlew test`).

## 검증 절차

1. `./gradlew build`
2. `./gradlew bootRun` (백그라운드 또는 별도 터미널)
3. 위 수동 검증 1~3 수행
4. `curl http://localhost:8080/v3/api-docs | jq '.components.schemas'` — DTO 스키마 자동 추출 확인
5. (선택) Swagger UI에서 회원 가입 API "Try it out" → 실제 가입 동작 확인
