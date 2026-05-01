package com.example.course.enrollment;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

import com.example.course.course.domain.Course;
import com.example.course.course.repository.CourseRepository;
import com.example.course.user.domain.User;
import com.example.course.user.domain.UserType;

@DataJpaTest
class CourseRepositoryConditionalUpdateTest {

  @Autowired private TestEntityManager em;

  @Autowired private CourseRepository courseRepository;

  private User persistInstructor() {
    return em.persistFlushFind(
        User.builder()
            .name("i")
            .email("i@x.com")
            .phone("010-1111-1111")
            .passwordHash("$2a$10$dummyhashdummyhashdummyhashdummyhashdummyhashdummyhash55")
            .userType(UserType.INSTRUCTOR)
            .createdAt(Instant.now())
            .build());
  }

  private Course persistCourse(User instructor, int max, int count) {
    return em.persistFlushFind(
        Course.builder()
            .title("c")
            .maxCapacity(max)
            .price(0)
            .enrollmentCount(count)
            .instructor(instructor)
            .createdAt(Instant.now())
            .build());
  }

  @Test
  @DisplayName("정원 여유 있음 → 영향 행 1, enrollmentCount +1")
  void 정원_여유_시_증가() {
    User instructor = persistInstructor();
    Course course = persistCourse(instructor, 10, 5);

    int affected = courseRepository.increaseEnrollmentCount(course.getId());

    assertThat(affected).isEqualTo(1);
    Course reloaded = em.find(Course.class, course.getId());
    assertThat(reloaded.getEnrollmentCount()).isEqualTo(6);
  }

  @Test
  @DisplayName("정원 가득 참 → 영향 행 0, enrollmentCount 변화 없음")
  void 정원_가득_시_0() {
    User instructor = persistInstructor();
    Course course = persistCourse(instructor, 10, 10);

    int affected = courseRepository.increaseEnrollmentCount(course.getId());

    assertThat(affected).isZero();
    Course reloaded = em.find(Course.class, course.getId());
    assertThat(reloaded.getEnrollmentCount()).isEqualTo(10);
  }

  @Test
  @DisplayName("존재하지 않는 강의 ID → 영향 행 0")
  void 강의_미존재_시_0() {
    int affected = courseRepository.increaseEnrollmentCount(99999L);

    assertThat(affected).isZero();
  }
}
