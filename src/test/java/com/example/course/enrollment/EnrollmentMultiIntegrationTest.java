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
import com.example.course.enrollment.dto.EnrollmentItemResponse;
import com.example.course.enrollment.dto.EnrollmentRequest;
import com.example.course.enrollment.dto.MultiEnrollmentResponse;
import com.example.course.enrollment.repository.EnrollmentRepository;
import com.example.course.user.domain.UserType;
import com.example.course.user.dto.SignUpRequest;
import com.example.course.user.repository.UserRepository;
import com.example.course.user.service.UserService;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EnrollmentMultiIntegrationTest {

  @Autowired private TestRestTemplate restTemplate;
  @Autowired private UserService userService;
  @Autowired private UserRepository userRepository;
  @Autowired private CourseRepository courseRepository;
  @Autowired private EnrollmentRepository enrollmentRepository;

  private Long instructorId;
  private Long studentId;

  @BeforeEach
  void setup() {
    instructorId =
        userService
            .signUp(
                new SignUpRequest("강사", "i@x.com", "010-1111-1111", "Pass12", UserType.INSTRUCTOR))
            .id();
    studentId =
        userService
            .signUp(new SignUpRequest("학생", "s@x.com", "010-2222-2222", "Pass12", UserType.STUDENT))
            .id();
  }

  @AfterEach
  void cleanup() {
    enrollmentRepository.deleteAll();
    courseRepository.deleteAll();
    userRepository.deleteAll();
  }

  private Long registerCourse(int max) {
    HttpHeaders h = new HttpHeaders();
    h.set("X-User-Id", instructorId.toString());
    return restTemplate
        .postForEntity(
            "/api/courses",
            new HttpEntity<>(new CreateCourseRequest("c", max, 0), h),
            CourseResponse.class)
        .getBody()
        .id();
  }

  private void fillToCapacity(Long courseId, int seats) {
    for (int i = 0; i < seats; i++) {
      Long sid =
          userService
              .signUp(
                  new SignUpRequest(
                      "u" + courseId + "-" + i,
                      "u" + courseId + "-" + i + "@x.com",
                      "010-9999-0000",
                      "Pass12",
                      UserType.STUDENT))
              .id();
      HttpHeaders h = new HttpHeaders();
      h.set("X-User-Id", sid.toString());
      restTemplate.postForEntity(
          "/api/enrollments",
          new HttpEntity<>(new EnrollmentRequest(List.of(courseId)), h),
          MultiEnrollmentResponse.class);
    }
  }

  private ResponseEntity<MultiEnrollmentResponse> enroll(List<Long> courseIds) {
    HttpHeaders h = new HttpHeaders();
    h.set("X-User-Id", studentId.toString());
    return restTemplate.postForEntity(
        "/api/enrollments",
        new HttpEntity<>(new EnrollmentRequest(courseIds), h),
        MultiEnrollmentResponse.class);
  }

  @Test
  @DisplayName("[SC-ENROLL-01] 다수 강의 전체 성공 — 3개 모두 정원 여유")
  void enroll_다수_강의_전체_성공() {
    Long a = registerCourse(10);
    Long b = registerCourse(10);
    Long c = registerCourse(10);

    ResponseEntity<MultiEnrollmentResponse> resp = enroll(List.of(a, b, c));

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
    MultiEnrollmentResponse body = resp.getBody();
    assertThat(body.results()).hasSize(3);
    assertThat(body.results()).extracting(EnrollmentItemResponse::status).containsOnly("SUCCESS");
    assertThat(body.results())
        .extracting(EnrollmentItemResponse::courseId)
        .containsExactly(a, b, c);
    assertThat(body.summary().total()).isEqualTo(3);
    assertThat(body.summary().succeeded()).isEqualTo(3);
    assertThat(body.summary().failed()).isZero();
    assertThat(enrollmentRepository.count()).isEqualTo(3);
  }

  @Test
  @DisplayName("[SC-ENROLL-02] 모두 정원 초과 — 모두 COURSE_FULL, 카운터 변화 없음")
  void enroll_모두_정원_초과() {
    Long a = registerCourse(1);
    Long b = registerCourse(1);
    fillToCapacity(a, 1);
    fillToCapacity(b, 1);
    long before = enrollmentRepository.count();

    ResponseEntity<MultiEnrollmentResponse> resp = enroll(List.of(a, b));

    MultiEnrollmentResponse body = resp.getBody();
    assertThat(body.results())
        .extracting(EnrollmentItemResponse::errorCode)
        .containsOnly("COURSE_FULL");
    assertThat(body.summary().succeeded()).isZero();
    assertThat(body.summary().failed()).isEqualTo(2);
    assertThat(enrollmentRepository.count()).isEqualTo(before);
    assertThat(courseRepository.findById(a).orElseThrow().getEnrollmentCount()).isEqualTo(1);
    assertThat(courseRepository.findById(b).orElseThrow().getEnrollmentCount()).isEqualTo(1);
  }

  @Test
  @DisplayName("[SC-ENROLL-05] 존재하지 않는 강의 ID 포함 — 부분 처리")
  void enroll_존재하지_않는_강의_부분_실패() {
    Long a = registerCourse(10);

    ResponseEntity<MultiEnrollmentResponse> resp = enroll(List.of(a, 99999L));

    MultiEnrollmentResponse body = resp.getBody();
    assertThat(body.results()).hasSize(2);
    assertThat(body.results().get(0).courseId()).isEqualTo(a);
    assertThat(body.results().get(0).status()).isEqualTo("SUCCESS");
    assertThat(body.results().get(1).courseId()).isEqualTo(99999L);
    assertThat(body.results().get(1).status()).isEqualTo("FAILED");
    assertThat(body.results().get(1).errorCode()).isEqualTo("COURSE_NOT_FOUND");
    assertThat(body.summary().succeeded()).isEqualTo(1);
    assertThat(body.summary().failed()).isEqualTo(1);
  }
}
