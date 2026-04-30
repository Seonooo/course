package com.example.course.course;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import com.example.course.course.domain.Course;
import com.example.course.course.dto.CourseListItem;
import com.example.course.course.repository.CourseRepository;
import com.example.course.user.domain.User;
import com.example.course.user.domain.UserType;

@DataJpaTest
class CourseListRepositoryTest {

  @Autowired private TestEntityManager em;

  @Autowired private CourseRepository courseRepository;

  private User createInstructor(String email) {
    return em.persistFlushFind(
        User.builder()
            .name("김강사")
            .email(email)
            .phone("010-1111-1111")
            .passwordHash("$2a$10$dummyhashdummyhashdummyhashdummyhashdummyhashdummyhash55")
            .userType(UserType.INSTRUCTOR)
            .createdAt(Instant.now())
            .build());
  }

  private Course persistCourse(
      User instructor, String title, int max, int count, Instant createdAt) {
    return em.persistFlushFind(
        Course.builder()
            .title(title)
            .maxCapacity(max)
            .price(1000)
            .enrollmentCount(count)
            .instructor(instructor)
            .createdAt(createdAt)
            .build());
  }

  @Test
  @DisplayName("[SC-COURSE-LIST-04] sort=recent 시 createdAt 내림차순")
  void list_sort_recent_정렬() {
    User u = createInstructor("a@x.com");
    persistCourse(u, "A", 10, 0, Instant.parse("2026-04-01T10:00:00Z"));
    persistCourse(u, "B", 10, 0, Instant.parse("2026-04-15T10:00:00Z"));
    persistCourse(u, "C", 10, 0, Instant.parse("2026-04-30T10:00:00Z"));

    Page<CourseListItem> result =
        courseRepository.findCourseListItems(
            PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt")));

    assertThat(result.getContent())
        .extracting(CourseListItem::title)
        .containsExactly("C", "B", "A");
  }

  @Test
  @DisplayName("[SC-COURSE-LIST-05] sort=popular 시 enrollmentCount 내림차순")
  void list_sort_popular_정렬() {
    User u = createInstructor("b@x.com");
    persistCourse(u, "A", 10, 5, Instant.now());
    persistCourse(u, "B", 10, 8, Instant.now());
    persistCourse(u, "C", 10, 2, Instant.now());

    Page<CourseListItem> result =
        courseRepository.findCourseListItems(
            PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "enrollmentCount")));

    assertThat(result.getContent())
        .extracting(CourseListItem::title)
        .containsExactly("B", "A", "C");
    assertThat(result.getContent().get(0).enrollmentCount()).isEqualTo(8);
  }

  @Test
  @DisplayName("[SC-COURSE-LIST-06] sort=rate 시 enrollmentCount/maxCapacity 내림차순")
  void list_sort_rate_정렬() {
    User u = createInstructor("c@x.com");
    persistCourse(u, "A", 10, 5, Instant.now()); // 0.50
    persistCourse(u, "B", 20, 18, Instant.now()); // 0.90
    persistCourse(u, "C", 100, 30, Instant.now()); // 0.30

    Page<CourseListItem> result =
        courseRepository.findCourseListItemsByRate(PageRequest.of(0, 20, Sort.unsorted()));

    assertThat(result.getContent())
        .extracting(CourseListItem::title)
        .containsExactly("B", "A", "C");
  }
}
