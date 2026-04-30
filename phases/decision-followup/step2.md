# Step 2 — Course Listing 정렬 다단 tiebreaker

> 결정 ③ 모든 정렬에 `created_at DESC, id DESC` 다단 tiebreaker 적용.

## 의존 컨텍스트
- `docs/api-spec.md` §4.3 정렬 표 + tiebreaker 사유 박스
- `docs/testing.md` §11.11 (`SC-COURSE-LIST-TIEBREAKER-01`, `-02`)
- `docs/erd.md` §5 정렬 인덱스 결정 (운영 인덱스는 OOS, MVP는 풀 스캔)
- 기존 코드: `CourseSort`, `CourseRepository`

## 작업

### 1. `CourseSort` enum — 다단 정렬 키

`com.example.course.course.domain.CourseSort`:

```java
public enum CourseSort {
  RECENT,
  POPULAR,
  RATE;

  public static CourseSort from(String value) {
    if (value == null || value.isBlank()) return RECENT;
    return CourseSort.valueOf(value.toUpperCase());
  }

  public Sort sortObject() {
    return switch (this) {
      case RECENT -> Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id"));
      case POPULAR -> Sort.by(Sort.Direction.DESC, "enrollmentCount")
          .and(Sort.by(Sort.Direction.DESC, "createdAt"))
          .and(Sort.by(Sort.Direction.DESC, "id"));
      case RATE -> Sort.unsorted(); // RATE는 Repository에서 명시적 ORDER BY (계산 컬럼)
    };
  }
}
```

### 2. `CourseRepository.findCourseListItemsByRate` — ORDER BY 다단

`com.example.course.course.repository.CourseRepository`:

```java
@Query(
    """
    SELECT new com.example.course.course.dto.CourseListItem(
      c.id, c.title, c.price, c.maxCapacity, c.enrollmentCount,
      new com.example.course.course.dto.InstructorSummary(u.id, u.name),
      c.createdAt)
    FROM Course c JOIN c.instructor u
    ORDER BY (c.enrollmentCount * 1.0 / c.maxCapacity) DESC, c.createdAt DESC, c.id DESC
    """)
Page<CourseListItem> findCourseListItemsByRate(Pageable pageable);
```

> RECENT/POPULAR는 `Sort.by`가 자동으로 ORDER BY 절 생성. RATE만 계산 컬럼이라 명시 필요.

### 3. 테스트 추가

#### `CourseListRepositoryTest` (`@DataJpaTest`)
- `SC-COURSE-LIST-TIEBREAKER-01`: 4개 강의 (모두 `enrollment_count=0`, B/C는 `created_at` 동일)
  - `sort=POPULAR` 호출 → content 순서가 [D, C, B, A]임을 검증
  - 1차 동률 → 2차 created_at DESC → 3차 id DESC

#### `CourseListIntegrationTest` (`@SpringBootTest`)
- `SC-COURSE-LIST-TIEBREAKER-02`: 25개 강의 모두 `enrollment_count=0` 등록
  - `page=0/1/2&size=10` 세 번 호출
  - 세 페이지 content 합집합이 정확히 25개 서로 다른 강의임을 검증
  - 중복/누락 없음

#### 기존 테스트 회귀
- `SC-COURSE-LIST-04/05/06` (정렬 옵션별)이 다단 정렬 적용 후에도 통과 — 1차 키만으로 결과 결정되는 데이터셋이라 영향 없음.

## AC

```bash
./gradlew build
./gradlew test --tests "*CourseList*"
./gradlew test  # 전체 회귀
```

시나리오 통과:
- `SC-COURSE-LIST-TIEBREAKER-01` (다단 정렬 결정성)
- `SC-COURSE-LIST-TIEBREAKER-02` (페이지네이션 안정성)

회귀: `course-mvp-backend` + `decision-followup/step0~1` 모두 통과.

## 검증 절차

1. `./gradlew build`
2. `./gradlew test`
3. (선택) cURL — 동률 강의 다수일 때 페이지 안정성 확인:
   ```bash
   curl 'http://localhost:8080/api/courses?sort=popular&page=0&size=10' | jq '.content[].id'
   curl 'http://localhost:8080/api/courses?sort=popular&page=1&size=10' | jq '.content[].id'
   # 두 페이지의 id 집합이 disjoint이어야 함
   ```
