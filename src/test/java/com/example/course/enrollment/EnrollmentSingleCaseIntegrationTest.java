package com.example.course.enrollment;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.example.course.course.dto.CourseResponse;
import com.example.course.course.dto.CreateCourseRequest;
import com.example.course.course.repository.CourseRepository;
import com.example.course.enrollment.dto.EnrollmentRequest;
import com.example.course.enrollment.dto.MultiEnrollmentResponse;
import com.example.course.enrollment.repository.EnrollmentRepository;
import com.example.course.user.domain.UserType;
import com.example.course.user.dto.SignUpRequest;
import com.example.course.user.repository.UserRepository;
import com.example.course.user.service.UserService;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EnrollmentSingleCaseIntegrationTest {

  @Autowired private TestRestTemplate restTemplate;
  @Autowired private UserService userService;
  @Autowired private UserRepository userRepository;
  @Autowired private CourseRepository courseRepository;
  @Autowired private EnrollmentRepository enrollmentRepository;

  private Long instructorId;
  private Long instructor2Id;
  private Long studentId;

  @BeforeEach
  void setup() {
    instructorId =
        userService
            .signUp(
                new SignUpRequest(
                    "김강사", "i1@x.com", "010-1111-1111", "Pass12", UserType.INSTRUCTOR))
            .id();
    instructor2Id =
        userService
            .signUp(
                new SignUpRequest(
                    "박강사", "i2@x.com", "010-2222-2222", "Pass12", UserType.INSTRUCTOR))
            .id();
    studentId =
        userService
            .signUp(
                new SignUpRequest("이수강", "s@x.com", "010-3333-3333", "Pass12", UserType.STUDENT))
            .id();
  }

  @AfterEach
  void cleanup() {
    enrollmentRepository.deleteAll();
    courseRepository.deleteAll();
    userRepository.deleteAll();
  }

  private Long registerCourse(Long instructorId, int max, int price) {
    HttpHeaders h = new HttpHeaders();
    h.set("X-User-Id", instructorId.toString());
    return restTemplate
        .postForEntity(
            "/api/courses",
            new HttpEntity<>(new CreateCourseRequest("c", max, price), h),
            CourseResponse.class)
        .getBody()
        .id();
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
  @DisplayName("[SC-ENROLL-01-단일] 정상 신청 — 200 + SUCCESS + 카운터 +1")
  void enroll_단일_정상_신청() {
    Long courseId = registerCourse(instructorId, 10, 0);

    ResponseEntity<MultiEnrollmentResponse> resp = enroll(studentId, List.of(courseId));

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(resp.getBody()).isNotNull();
    assertThat(resp.getBody().results()).hasSize(1);
    assertThat(resp.getBody().results().get(0).status()).isEqualTo("SUCCESS");
    assertThat(resp.getBody().results().get(0).enrollmentId()).isPositive();
    assertThat(resp.getBody().summary().succeeded()).isEqualTo(1);
    assertThat(courseRepository.findById(courseId).orElseThrow().getEnrollmentCount()).isEqualTo(1);
  }

  @Test
  @DisplayName("[SC-ENROLL-02-단일] 정원 초과 → 200 + FAILED COURSE_FULL")
  void enroll_단일_정원_초과() {
    Long courseId = registerCourse(instructorId, 10, 0);
    // 카운터를 정원까지 올림 (다른 학생들로)
    for (int i = 0; i < 10; i++) {
      Long sid =
          userService
              .signUp(
                  new SignUpRequest(
                      "u" + i, "u" + i + "@x.com", "010-9999-0000", "Pass12", UserType.STUDENT))
              .id();
      enroll(sid, List.of(courseId));
    }

    ResponseEntity<MultiEnrollmentResponse> resp = enroll(studentId, List.of(courseId));

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(resp.getBody().results().get(0).status()).isEqualTo("FAILED");
    assertThat(resp.getBody().results().get(0).errorCode()).isEqualTo("COURSE_FULL");
    assertThat(resp.getBody().summary().succeeded()).isZero();
  }

  @Test
  @DisplayName("[SC-ENROLL-05-단일] 존재하지 않는 강의 → 200 + FAILED COURSE_NOT_FOUND")
  void enroll_단일_강의_미존재() {
    ResponseEntity<MultiEnrollmentResponse> resp = enroll(studentId, List.of(99999L));

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(resp.getBody().results().get(0).status()).isEqualTo("FAILED");
    assertThat(resp.getBody().results().get(0).errorCode()).isEqualTo("COURSE_NOT_FOUND");
  }

  @Test
  @DisplayName("[SC-ENROLL-06] 강사도 다른 강사의 강의를 신청할 수 있다")
  void enroll_강사도_신청_가능() {
    Long otherCourseId = registerCourse(instructor2Id, 10, 0);

    ResponseEntity<MultiEnrollmentResponse> resp = enroll(instructorId, List.of(otherCourseId));

    assertThat(resp.getBody().results().get(0).status()).isEqualTo("SUCCESS");
  }

  @Test
  @DisplayName("[SC-ENROLL-07] 강사가 자기 자신의 강의를 신청할 수 있다")
  void enroll_자기_강의_신청_가능() {
    Long selfCourseId = registerCourse(instructorId, 10, 0);

    ResponseEntity<MultiEnrollmentResponse> resp = enroll(instructorId, List.of(selfCourseId));

    assertThat(resp.getBody().results().get(0).status()).isEqualTo("SUCCESS");
  }
}
