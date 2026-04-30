package com.example.course.enrollment;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.example.course.course.domain.Course;
import com.example.course.course.repository.CourseRepository;
import com.example.course.enrollment.domain.EnrollmentResult;
import com.example.course.enrollment.repository.EnrollmentRepository;
import com.example.course.enrollment.service.SingleEnrollmentExecutor;
import com.example.course.user.domain.User;
import com.example.course.user.domain.UserType;
import com.example.course.user.repository.UserRepository;

@SpringBootTest
class SingleEnrollmentExecutorTest {

  @Autowired private SingleEnrollmentExecutor executor;
  @Autowired private UserRepository userRepository;
  @Autowired private CourseRepository courseRepository;
  @Autowired private EnrollmentRepository enrollmentRepository;

  private Long studentId;
  private Long instructorId;

  @BeforeEach
  void setup() {
    User student =
        userRepository.save(
            User.builder()
                .name("s")
                .email("s@x.com")
                .phone("010-1111-1111")
                .passwordHash("$2a$10$dummyhashdummyhashdummyhashdummyhashdummyhashdummyhash55")
                .userType(UserType.STUDENT)
                .createdAt(Instant.now())
                .build());
    User instructor =
        userRepository.save(
            User.builder()
                .name("i")
                .email("i@x.com")
                .phone("010-2222-2222")
                .passwordHash("$2a$10$dummyhashdummyhashdummyhashdummyhashdummyhashdummyhash55")
                .userType(UserType.INSTRUCTOR)
                .createdAt(Instant.now())
                .build());
    studentId = student.getId();
    instructorId = instructor.getId();
  }

  @AfterEach
  void cleanup() {
    enrollmentRepository.deleteAll();
    courseRepository.deleteAll();
    userRepository.deleteAll();
  }

  private Course saveCourse(int max, int count) {
    User instructor = userRepository.findById(instructorId).orElseThrow();
    return courseRepository.save(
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
  @DisplayName("정원 여유 → Success + 카운터 +1 + enrollments 1건")
  void 정원_여유_Success() {
    Course course = saveCourse(10, 0);

    EnrollmentResult result = executor.enrollOne(studentId, course.getId());

    assertThat(result).isInstanceOf(EnrollmentResult.Success.class);
    EnrollmentResult.Success success = (EnrollmentResult.Success) result;
    assertThat(success.courseId()).isEqualTo(course.getId());
    assertThat(success.enrollmentId()).isPositive();
    assertThat(courseRepository.findById(course.getId()).orElseThrow().getEnrollmentCount())
        .isEqualTo(1);
    assertThat(enrollmentRepository.count()).isEqualTo(1);
  }

  @Test
  @DisplayName("정원 가득 → Failure(COURSE_FULL) + 카운터 변화 없음")
  void 정원_가득_Failure() {
    Course course = saveCourse(10, 10);

    EnrollmentResult result = executor.enrollOne(studentId, course.getId());

    assertThat(result).isInstanceOf(EnrollmentResult.Failure.class);
    assertThat(((EnrollmentResult.Failure) result).errorCode()).isEqualTo("COURSE_FULL");
    assertThat(courseRepository.findById(course.getId()).orElseThrow().getEnrollmentCount())
        .isEqualTo(10);
    assertThat(enrollmentRepository.count()).isZero();
  }

  @Test
  @DisplayName("동일 회원 동일 강의 재신청 → Failure(DUPLICATE_ENROLLMENT) (사전 existsBy 검증)")
  void 중복_신청_Failure() {
    Course course = saveCourse(10, 0);

    executor.enrollOne(studentId, course.getId());
    EnrollmentResult result = executor.enrollOne(studentId, course.getId());

    assertThat(result).isInstanceOf(EnrollmentResult.Failure.class);
    assertThat(((EnrollmentResult.Failure) result).errorCode()).isEqualTo("DUPLICATE_ENROLLMENT");
    assertThat(courseRepository.findById(course.getId()).orElseThrow().getEnrollmentCount())
        .isEqualTo(1);
  }

  @Test
  @DisplayName("존재하지 않는 강의 → Failure(COURSE_NOT_FOUND)")
  void 강의_미존재_Failure() {
    EnrollmentResult result = executor.enrollOne(studentId, 99999L);

    assertThat(result).isInstanceOf(EnrollmentResult.Failure.class);
    assertThat(((EnrollmentResult.Failure) result).errorCode()).isEqualTo("COURSE_NOT_FOUND");
  }
}
