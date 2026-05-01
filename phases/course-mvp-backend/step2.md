# Step 2 — Course 도메인: 강의 등록 + 목록 조회

## 의존 컨텍스트
- `docs/erd.md` §2.2 courses 테이블, §5 정렬 인덱스
- `docs/api-spec.md` §4.2 POST /api/courses, §4.3 GET /api/courses
- `docs/testing.md` §10, §11 (`SC-COURSE-*`, `SC-COURSE-LIST-*`)
- `docs/rules/coding.md` §13 JPA — **§13.2 N+1 방어 (DTO Projection 1순위), §13.4 readOnly**
- `docs/architecture.md` §8.2 정렬 옵션 확장 — `CourseSort` enum + Strategy
- `docs/concurrency.md` §2 (조건부 UPDATE 카운터, step4에서 사용)

## 작업

### 도메인 (`com.example.course.course.domain`)
- `Course` Entity
  - 필드: `id`, `title`, `maxCapacity`, `price`, `enrollmentCount (default 0)`, `instructor (ManyToOne LAZY → User)`, `createdAt`
  - `@Entity`, `@Getter`, `@NoArgsConstructor(PROTECTED)`, `@Builder` private 생성자
  - `@ManyToOne(fetch = LAZY)` 명시 — N+1 방어를 위해 **목록 조회는 Course 엔티티를 거치지 않음**
  - 도메인 메서드: `Course.create(title, maxCapacity, price, instructor)`
- `CourseSort` enum
  - 값: `RECENT`, `POPULAR`, `RATE`
  - 메서드: `from(String)` (대소문자 무시), 미지원 값 → `IllegalArgumentException`
  - 정적 매핑: enum이 자체 정렬 표현(JPQL fragment 또는 `Sort` 객체) 보유

### Repository (`com.example.course.course.repository`)
- `CourseRepository extends JpaRepository<Course, Long>`
- **목록 조회 — DTO Projection 사용** ([coding.md §13.2 예시](../../docs/rules/coding.md))
  - 별도 메서드 3개 또는 `CourseSort` 분기 1개 설계 자율
  - 신청률 정렬: `enrollment_count * 1.0 / max_capacity` 표현식 ORDER BY

### DTO (`com.example.course.course.dto`)
- `CreateCourseRequest` (Record + Bean Validation): `title`, `maxCapacity (>0)`, `price (>=0)`
- `InstructorSummary` (Record): `id`, `name`
- `CourseResponse` (Record): `id, title, maxCapacity, price, enrollmentCount, instructor:InstructorSummary, createdAt` (단건 응답)
- `CourseListItem` (Record, **DTO Projection 대상**): `id, title, price, maxCapacity, enrollmentCount, instructor:InstructorSummary, createdAt`

### 공통 DTO (`com.example.course.common.dto`)
- `PageResponse<T>` (Record): `content, page, size, totalElements, totalPages` — 모든 페이징 응답 공통 형식 ([api-spec.md §2.4](../../docs/api-spec.md))

### Service (`com.example.course.course.service`)
- `CourseService.createCourse(userId, CreateCourseRequest): CourseResponse`
  - `@Transactional`
  - 흐름: 강사 권한 검증(`UserType.INSTRUCTOR`만 허용, 아니면 `ForbiddenException`) → User 조회 → Course 생성·저장
- `CourseService.getCourses(Pageable, CourseSort): PageResponse<CourseListItem>`
  - `@Transactional(readOnly = true)`
  - DTO Projection 쿼리 호출

### Controller (`com.example.course.course.controller`)
- `CourseController` `@RestController`, `@RequestMapping("/api/courses")`
- `POST /api/courses` — `@RequestHeader("X-User-Id") Long userId`로 임시 추출 (정식 인증은 step3)
- `GET /api/courses` — query: `page (default 0)`, `size (default 20, 1~100)`, `sort (default recent)`
  - 파라미터 검증: `@Min(0)`, `@Min(1) @Max(100)`, `CourseSort.from()` 호출
  - 잘못된 파라미터 → `InvalidPageParameterException` (400, `INVALID_PAGE_PARAMETER`)

### 예외
- `ForbiddenException` (403, `FORBIDDEN`) — 권한 부족
- `CourseNotFoundException` (404, `COURSE_NOT_FOUND`) — 다른 step에서도 사용
- `InvalidPageParameterException` (400, `INVALID_PAGE_PARAMETER`)

### 테스트
- `CourseRegisterControllerTest` (`@WebMvcTest`) — `SC-COURSE-02` (SC-COURSE-03은 step3에서 인증 ArgumentResolver 도입 시 추가)
- `CourseRegisterIntegrationTest` (`@SpringBootTest`) — `SC-COURSE-01`, `SC-COURSE-04~07`
- `CourseListControllerTest` (`@WebMvcTest`) — `SC-COURSE-LIST-03` (Outline)
- `CourseListRepositoryTest` (`@DataJpaTest`) — `SC-COURSE-LIST-04~06` (정렬 검증)
- `CourseListIntegrationTest` (`@SpringBootTest`) — `SC-COURSE-LIST-01, 02, 07, 08, 08-OOR, 09, COMBO-01`

## AC

```bash
./gradlew build
./gradlew test --tests "*Course*"
```

시나리오 통과:
- `SC-COURSE-01, 02, 04~07` (강의 등록 — SC-COURSE-03은 step3 영역)
- `SC-COURSE-LIST-01~09`, `SC-COURSE-LIST-08-OOR`, `SC-COURSE-LIST-COMBO-01` (목록 조회)
- **`SC-COURSE-LIST-NPLUS1-01`** N+1 미발생 (목록 1 + count 1 = 2 쿼리)

**N+1 검증** (`SC-COURSE-LIST-NPLUS1-01`):
- 별도 테스트 클래스 또는 메서드: `CourseListNPlusOneTest` (`@SpringBootTest`)
- **검증 도구: Hibernate Statistics** (외부 라이브러리 의존성 없음)
  - `application-test.yml`의 `spring.jpa.properties.hibernate.generate_statistics=true` 활성 필수 (step0에서 설정)
  - 테스트 메서드:
    ```java
    Statistics stats = entityManager.getEntityManagerFactory()
        .unwrap(SessionFactory.class).getStatistics();
    stats.clear();

    // 강사 1명 + 강의 25개 setup (size=20보다 많게 — Spring Data Page의 count 쿼리 short-circuit 회피)
    courseService.getCourses(0, 20, CourseSort.RECENT);

    long queryCount = stats.getPrepareStatementCount();
    assertThat(queryCount).isEqualTo(2L);  // content 1 + count 1
    ```
  - **결정**: `Page<T>`는 자동으로 count 쿼리를 추가 발행 → **2 쿼리 (목록 1 + count 1) 허용**. 단 N+1 의심되는 instructor join은 1 쿼리에 포함되어야 함
- 검증 강의 수: **25개 이상** (size=20보다 많아야 count 쿼리가 정상 발행됨). N=1 vs N+1 차이는 (1 vs 1+25=26)로 명확

## 검증 절차
1. `./gradlew build`
2. `./gradlew test --tests "*Course*"`
3. (선택) bootRun 후:
   ```bash
   # 강사로 로그인 (X-User-Id=1 가정)
   curl -X POST http://localhost:8080/api/courses \
     -H "Content-Type: application/json" -H "X-User-Id: 1" \
     -d '{"title":"스프링 입문","maxCapacity":10,"price":50000}'

   curl "http://localhost:8080/api/courses?sort=popular"
   ```
