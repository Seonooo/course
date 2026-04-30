package com.example.course.enrollment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;

import com.example.course.course.domain.Course;
import com.example.course.enrollment.domain.Enrollment;
import com.example.course.enrollment.repository.EnrollmentRepository;
import com.example.course.user.domain.User;
import com.example.course.user.domain.UserType;

@DataJpaTest
class EnrollmentRepositoryTest {

  @Autowired private TestEntityManager em;

  @Autowired private EnrollmentRepository enrollmentRepository;

  private User persistUser(String email) {
    return em.persistFlushFind(
        User.builder()
            .name("u")
            .email(email)
            .phone("010-1111-1111")
            .passwordHash("$2a$10$dummyhashdummyhashdummyhashdummyhashdummyhashdummyhash55")
            .userType(UserType.STUDENT)
            .createdAt(Instant.now())
            .build());
  }

  private Course persistCourse(User instructor) {
    return em.persistFlushFind(
        Course.builder()
            .title("c")
            .maxCapacity(10)
            .price(0)
            .enrollmentCount(0)
            .instructor(instructor)
            .createdAt(Instant.now())
            .build());
  }

  @Test
  @DisplayName("(user_id, course_id) UNIQUE 제약 — 동일 회원의 동일 강의 중복 신청 시 DataIntegrityViolation")
  void unique_제약_위반_시_예외() {
    User instructor = persistUser("inst@x.com");
    User student = persistUser("stu@x.com");
    Course course = persistCourse(instructor);

    enrollmentRepository.saveAndFlush(Enrollment.create(student, course));

    assertThatThrownBy(() -> enrollmentRepository.saveAndFlush(Enrollment.create(student, course)))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  @DisplayName("existsByUserIdAndCourseId — 등록되어 있으면 true, 아니면 false")
  void existsByUserIdAndCourseId_동작() {
    User instructor = persistUser("inst@x.com");
    User student = persistUser("stu@x.com");
    Course course = persistCourse(instructor);

    assertThat(enrollmentRepository.existsByUserIdAndCourseId(student.getId(), course.getId()))
        .isFalse();

    enrollmentRepository.saveAndFlush(Enrollment.create(student, course));

    assertThat(enrollmentRepository.existsByUserIdAndCourseId(student.getId(), course.getId()))
        .isTrue();
  }
}
