package com.example.course.enrollment;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.example.course.common.idempotency.IdempotencyKeyRepository;
import com.example.course.course.domain.Course;
import com.example.course.course.repository.CourseRepository;
import com.example.course.enrollment.dto.EnrollmentRequest;
import com.example.course.enrollment.dto.MultiEnrollmentResponse;
import com.example.course.enrollment.repository.EnrollmentRepository;
import com.example.course.support.ConcurrencyTestSupport;
import com.example.course.user.domain.User;
import com.example.course.user.domain.UserType;
import com.example.course.user.repository.UserRepository;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class EnrollmentIntegrityTest {

  @Autowired private TestRestTemplate restTemplate;
  @Autowired private UserRepository userRepository;
  @Autowired private CourseRepository courseRepository;
  @Autowired private EnrollmentRepository enrollmentRepository;
  @Autowired private IdempotencyKeyRepository idempotencyKeyRepository;
  @Autowired private PasswordEncoder passwordEncoder;
  @Autowired private EntityManager entityManager;

  private final List<Long> studentIds = new ArrayList<>();
  private Long courseId;

  @BeforeAll
  void setupAll() {
    enrollmentRepository.deleteAllInBatch();
    idempotencyKeyRepository.deleteAllInBatch();
    courseRepository.deleteAllInBatch();
    userRepository.deleteAllInBatch();

    String hash = passwordEncoder.encode("Pass12");

    User instructor =
        userRepository.save(
            User.builder()
                .name("강사")
                .email("inst@x.com")
                .phone("010-1111-1111")
                .passwordHash(hash)
                .userType(UserType.INSTRUCTOR)
                .createdAt(Instant.now())
                .build());

    for (int i = 0; i < 100; i++) {
      User student =
          userRepository.save(
              User.builder()
                  .name("학생" + i)
                  .email("s" + i + "@x.com")
                  .phone("010-1000-" + String.format("%04d", i))
                  .passwordHash(hash)
                  .userType(UserType.STUDENT)
                  .createdAt(Instant.now())
                  .build());
      studentIds.add(student.getId());
    }

    courseId =
        courseRepository
            .save(
                Course.builder()
                    .title("정합성검증")
                    .maxCapacity(10)
                    .price(0)
                    .enrollmentCount(0)
                    .instructor(instructor)
                    .createdAt(Instant.now())
                    .build())
            .getId();
  }

  @AfterEach
  void cleanup() {
    enrollmentRepository.deleteAllInBatch();
    idempotencyKeyRepository.deleteAllInBatch();
  }

  @Test
  @DisplayName("[SC-ENROLL-INTEGRITY-01] 동시성 시나리오 실행 후 카운터 ↔ 실제 레코드 수 일치")
  @SuppressWarnings("unchecked")
  void counter_matches_actual_records() throws InterruptedException {
    // 정원 10에 동시 100건 신청 → 카운터·레코드 모두 정확히 10이어야
    ConcurrencyTestSupport.runConcurrently(
        100,
        idx -> {
          HttpHeaders h = new HttpHeaders();
          h.set("X-User-Id", studentIds.get(idx).toString());
          restTemplate.postForEntity(
              "/api/enrollments",
              new HttpEntity<>(new EnrollmentRequest(List.of(courseId)), h),
              MultiEnrollmentResponse.class);
        });

    List<Object[]> mismatches =
        entityManager
            .createNativeQuery(
                """
                SELECT c.id, c.enrollment_count, COUNT(e.id) AS actual
                  FROM courses c
                  LEFT JOIN enrollments e ON c.id = e.course_id
                 GROUP BY c.id, c.enrollment_count
                HAVING c.enrollment_count <> COUNT(e.id)
                """)
            .getResultList();

    assertThat(mismatches).as("courses.enrollment_count와 실제 enrollments 레코드 수 불일치 행").isEmpty();
    assertThat(courseRepository.findById(courseId).orElseThrow().getEnrollmentCount())
        .isEqualTo(10);
    assertThat(enrollmentRepository.count()).isEqualTo(10);
  }
}
