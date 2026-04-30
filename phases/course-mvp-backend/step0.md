# Step 0 — 프로젝트 셋업

## 의존 컨텍스트
- `docs/architecture.md` §2 기술 스택, §3 패키지 구조
- `docs/rules/coding.md` §1 패키지, §7 Spotless, §8 기타 규칙
- `docs/run.md` §1~2 사전 요구사항, 빌드

## 작업

### 빌드 환경
- `build.gradle.kts` (Kotlin DSL)
  - Java 21
  - Spring Boot 3.x
  - 의존성: `spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `spring-boot-starter-validation`
  - DB: `com.h2database:h2` (runtime)
  - Lombok: `compileOnly` + `annotationProcessor`
  - **암호화: `org.springframework.security:spring-security-crypto`** (BCrypt만 사용. `spring-boot-starter-security`는 도입하지 않음 — 자동 보안 필터로 인한 부수 효과 회피)
  - 테스트: `spring-boot-starter-test` (JUnit 5, AssertJ, Mockito 포함)
- Spotless 플러그인 (`com.diffplug.spotless`)
  - `googleJavaFormat()`, `importOrder()`, `removeUnusedImports()`, `endWithNewline()`
  - `tasks.named("check") { dependsOn("spotlessCheck") }`

### 설정 파일

#### `src/main/resources/application.yml`
- DataSource: `jdbc:h2:mem:coursedb;LOCK_TIMEOUT=10000`, user `sa`, 빈 password
- JPA: `ddl-auto=create-drop`, `show-sql=true`, `properties.hibernate.format_sql=true`
- H2 console enabled (`spring.h2.console.enabled=true`)
- **N+1 방어 베이스라인 설정** ([coding.md §13.8](../../docs/rules/coding.md)):
  ```yaml
  spring:
    jpa:
      properties:
        hibernate:
          default_batch_fetch_size: 100
          query:
            in_clause_parameter_padding: true
            fail_on_pagination_over_collection_fetch: true
  ```
  - `default_batch_fetch_size: 100` — ToOne/ToMany lazy load 시 IN 배치 (DTO Projection 누락 지점의 안전망)
  - `in_clause_parameter_padding: true` — Query Plan Cache 히트율 ↑
  - `fail_on_pagination_over_collection_fetch: true` — JOIN FETCH + 페이징의 인메모리 페이징을 **silent warning이 아닌 예외**로 전환

#### `src/test/resources/application.yml` (테스트 전용)
- 위 main 설정 상속 +
- **`spring.jpa.properties.hibernate.generate_statistics: true`** — N+1 검증 테스트(`SC-COURSE-LIST-NPLUS1-01`)에서 쿼리 카운트 측정에 필요

### 패키지 구조
다음 빈 패키지를 생성한다 ([architecture.md §3](../../docs/architecture.md), [coding.md §1](../../docs/rules/coding.md)).

```
com.example.course
├── user / course / enrollment   (빈 패키지, 후속 step에서 채움)
├── common
│   ├── auth
│   ├── exception
│   ├── idempotency
│   └── config
└── CourseApplication.java       @SpringBootApplication
```

### 기타
- `.gitignore`: `build/`, `.gradle/`, `.idea/`, `*.iml`, `out/`, `*.log`, `HELP.md`
- 루트에 `gradlew`, `gradlew.bat`, `gradle/` (Wrapper) 포함

## AC

```bash
./gradlew clean build
./gradlew spotlessCheck
./gradlew bootRun  # 8080 기동 확인 후 종료
```

모두 성공 종료(exit 0).

## 검증 절차
1. `./gradlew clean build` — 빌드·Spotless 통과
2. `./gradlew bootRun &` (백그라운드 기동)
3. `curl -s -o /dev/null -w "%{http_code}\n" http://localhost:8080/h2-console` — 200 확인
4. bootRun 종료 (PID 종료 또는 Ctrl+C)
