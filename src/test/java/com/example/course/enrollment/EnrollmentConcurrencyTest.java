package com.example.course.enrollment;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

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
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.example.course.common.idempotency.IdempotencyKeyRepository;
import com.example.course.course.domain.Course;
import com.example.course.course.repository.CourseRepository;
import com.example.course.enrollment.dto.EnrollmentItemResponse;
import com.example.course.enrollment.dto.EnrollmentRequest;
import com.example.course.enrollment.dto.MultiEnrollmentResponse;
import com.example.course.enrollment.repository.EnrollmentRepository;
import com.example.course.support.ConcurrencyTestSupport;
import com.example.course.user.domain.User;
import com.example.course.user.domain.UserType;
import com.example.course.user.repository.UserRepository;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class EnrollmentConcurrencyTest {

  @Autowired private TestRestTemplate restTemplate;
  @Autowired private UserRepository userRepository;
  @Autowired private CourseRepository courseRepository;
  @Autowired private EnrollmentRepository enrollmentRepository;
  @Autowired private IdempotencyKeyRepository idempotencyKeyRepository;
  @Autowired private PasswordEncoder passwordEncoder;
  @Autowired private JdbcTemplate jdbcTemplate;

  private final List<Long> studentIds = new ArrayList<>();
  private Long courseSmallId; // capacity 10
  private Long courseLargeAId; // capacity 100
  private Long courseLargeBId; // capacity 100

  @BeforeAll
  void allSetup() {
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

    courseSmallId =
        courseRepository
            .save(
                Course.builder()
                    .title("정원10")
                    .maxCapacity(10)
                    .price(0)
                    .enrollmentCount(0)
                    .instructor(instructor)
                    .createdAt(Instant.now())
                    .build())
            .getId();
    courseLargeAId =
        courseRepository
            .save(
                Course.builder()
                    .title("정원100A")
                    .maxCapacity(100)
                    .price(0)
                    .enrollmentCount(0)
                    .instructor(instructor)
                    .createdAt(Instant.now())
                    .build())
            .getId();
    courseLargeBId =
        courseRepository
            .save(
                Course.builder()
                    .title("정원100B")
                    .maxCapacity(100)
                    .price(0)
                    .enrollmentCount(0)
                    .instructor(instructor)
                    .createdAt(Instant.now())
                    .build())
            .getId();
  }

  @AfterEach
  void cleanupBetween() {
    enrollmentRepository.deleteAllInBatch();
    idempotencyKeyRepository.deleteAllInBatch();
    jdbcTemplate.update("UPDATE courses SET enrollment_count = 0");
  }

  private ResponseEntity<MultiEnrollmentResponse> enroll(Long userId, List<Long> courseIds) {
    HttpHeaders h = new HttpHeaders();
    h.set("X-User-Id", userId.toString());
    return restTemplate.postForEntity(
        "/api/enrollments",
        new HttpEntity<>(new EnrollmentRequest(courseIds), h),
        MultiEnrollmentResponse.class);
  }

  @Test
  @DisplayName("[SC-ENROLL-CONCURRENCY-01] 정원 10명 강의에 동시 100건 신청 시 정확히 10건만 SUCCESS")
  void enroll_정원_10_동시_100건() throws InterruptedException {
    AtomicInteger success = new AtomicInteger();
    AtomicInteger full = new AtomicInteger();
    AtomicInteger other = new AtomicInteger();

    ConcurrencyTestSupport.runConcurrently(
        100,
        idx -> {
          ResponseEntity<MultiEnrollmentResponse> resp =
              enroll(studentIds.get(idx), List.of(courseSmallId));
          if (resp.getStatusCode() != HttpStatus.OK || resp.getBody() == null) {
            other.incrementAndGet();
            return;
          }
          EnrollmentItemResponse item = resp.getBody().results().get(0);
          if ("SUCCESS".equals(item.status())) {
            success.incrementAndGet();
          } else if ("COURSE_FULL".equals(item.errorCode())) {
            full.incrementAndGet();
          } else {
            other.incrementAndGet();
          }
        });

    assertThat(success.get()).as("SUCCESS 정확히 10건").isEqualTo(10);
    assertThat(full.get()).as("COURSE_FULL 정확히 90건").isEqualTo(90);
    assertThat(other.get()).as("기타 응답 0건").isZero();
    assertThat(courseRepository.findById(courseSmallId).orElseThrow().getEnrollmentCount())
        .isEqualTo(10);
    assertThat(enrollmentRepository.count()).isEqualTo(10);
  }

  @Test
  @DisplayName("[SC-ENROLL-CONCURRENCY-02] 동일 회원이 동일 강의를 동시 5번 신청 시 1건만 SUCCESS")
  void enroll_동일_회원_동시_중복_방어() throws InterruptedException {
    Long studentId = studentIds.get(0);
    AtomicInteger success = new AtomicInteger();
    AtomicInteger duplicate = new AtomicInteger();
    AtomicInteger other = new AtomicInteger();

    ConcurrencyTestSupport.runConcurrently(
        5,
        idx -> {
          ResponseEntity<MultiEnrollmentResponse> resp = enroll(studentId, List.of(courseSmallId));
          EnrollmentItemResponse item = resp.getBody().results().get(0);
          if ("SUCCESS".equals(item.status())) {
            success.incrementAndGet();
          } else if ("DUPLICATE_ENROLLMENT".equals(item.errorCode())) {
            duplicate.incrementAndGet();
          } else {
            other.incrementAndGet();
          }
        });

    assertThat(success.get()).as("정확히 1건만 SUCCESS").isEqualTo(1);
    assertThat(duplicate.get()).as("나머지 4건 DUPLICATE_ENROLLMENT").isEqualTo(4);
    assertThat(other.get()).isZero();
    assertThat(courseRepository.findById(courseSmallId).orElseThrow().getEnrollmentCount())
        .isEqualTo(1);
    assertThat(enrollmentRepository.count()).isEqualTo(1);
  }

  @Test
  @DisplayName("[SC-ENROLL-CONCURRENCY-03] 50명이 [c1,c2,c3] 무작위 순서 동시 신청 — 데드락 미발생")
  void enroll_다수_강의_동시_데드락_미발생() throws InterruptedException {
    AtomicInteger errors = new AtomicInteger();

    ConcurrencyTestSupport.runConcurrently(
        50,
        idx -> {
          List<Long> ids = new ArrayList<>(List.of(courseSmallId, courseLargeAId, courseLargeBId));
          // 강의 c1(정원10)은 결과 SUCCESS 또는 COURSE_FULL — 데드락만 검증
          // 무작위 순서로 신청
          Collections.shuffle(ids);
          ResponseEntity<MultiEnrollmentResponse> resp = enroll(studentIds.get(idx), ids);
          if (resp.getStatusCode() != HttpStatus.OK || resp.getBody() == null) {
            errors.incrementAndGet();
            return;
          }
          for (EnrollmentItemResponse item : resp.getBody().results()) {
            String code = item.errorCode();
            // CannotAcquireLock 등 시스템 예외는 5xx로 응답 — code 검증
            if (code != null && (code.contains("LOCK") || code.contains("DEADLOCK"))) {
              errors.incrementAndGet();
            }
          }
        });

    assertThat(errors.get()).as("락/데드락 예외 0건").isZero();
    long large = enrollmentRepository.count();
    // 정원 100 강의 2개는 50건씩 = 100, 정원 10 강의는 10건. 총 110건
    assertThat(large).isEqualTo(50L + 50L + 10L);
    assertThat(courseRepository.findById(courseLargeAId).orElseThrow().getEnrollmentCount())
        .isEqualTo(50);
    assertThat(courseRepository.findById(courseLargeBId).orElseThrow().getEnrollmentCount())
        .isEqualTo(50);
    assertThat(courseRepository.findById(courseSmallId).orElseThrow().getEnrollmentCount())
        .isEqualTo(10);
  }
}
