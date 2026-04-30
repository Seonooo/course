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
class EnrollmentPartialIntegrationTest {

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

  private void fillCapacity(Long courseId) {
    Long sid =
        userService
            .signUp(
                new SignUpRequest(
                    "filler",
                    "f-" + courseId + "@x.com",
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

  private ResponseEntity<MultiEnrollmentResponse> enroll(List<Long> courseIds) {
    HttpHeaders h = new HttpHeaders();
    h.set("X-User-Id", studentId.toString());
    return restTemplate.postForEntity(
        "/api/enrollments",
        new HttpEntity<>(new EnrollmentRequest(courseIds), h),
        MultiEnrollmentResponse.class);
  }

  @Test
  @DisplayName("[SC-ENROLL-PARTIAL-01] 부분 성공/실패 — 순서 유지 + 트랜잭션 격리 + summary 정확성")
  void enroll_부분_성공_실패_응답_구조() {
    Long a = registerCourse(10); // 정원 여유
    Long b = registerCourse(1); // 정원 가득 채울 예정
    Long c = registerCourse(10); // 학생이 미리 신청해서 중복 케이스 만들 예정
    fillCapacity(b);
    enroll(List.of(c)); // 학생이 c에 신청 완료

    int countBefore = (int) courseRepository.findById(b).orElseThrow().getEnrollmentCount();

    ResponseEntity<MultiEnrollmentResponse> resp = enroll(List.of(a, b, c));

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
    MultiEnrollmentResponse body = resp.getBody();
    assertThat(body.results()).hasSize(3);

    // 순서 보장 — 요청 [a, b, c] 순서와 동일
    assertThat(body.results().get(0).courseId()).isEqualTo(a);
    assertThat(body.results().get(0).status()).isEqualTo("SUCCESS");
    assertThat(body.results().get(0).enrollmentId()).isPositive();

    assertThat(body.results().get(1).courseId()).isEqualTo(b);
    assertThat(body.results().get(1).status()).isEqualTo("FAILED");
    assertThat(body.results().get(1).errorCode()).isEqualTo("COURSE_FULL");

    assertThat(body.results().get(2).courseId()).isEqualTo(c);
    assertThat(body.results().get(2).status()).isEqualTo("FAILED");
    assertThat(body.results().get(2).errorCode()).isEqualTo("DUPLICATE_ENROLLMENT");

    // summary
    assertThat(body.summary().total()).isEqualTo(3);
    assertThat(body.summary().succeeded()).isEqualTo(1);
    assertThat(body.summary().failed()).isEqualTo(2);

    // 트랜잭션 격리 — A의 카운터만 +1, B는 변화 없음
    assertThat(courseRepository.findById(a).orElseThrow().getEnrollmentCount()).isEqualTo(1);
    assertThat(courseRepository.findById(b).orElseThrow().getEnrollmentCount())
        .isEqualTo(countBefore);
  }

  @Test
  @DisplayName("[SC-ENROLL-DEDUP-01] 단일 요청 내 중복 courseId — 첫 건 SUCCESS, 나머지 DUPLICATE_ENROLLMENT")
  void enroll_단일_요청_내_중복_courseId() {
    Long a = registerCourse(10);
    Long b = registerCourse(10);

    ResponseEntity<MultiEnrollmentResponse> resp = enroll(List.of(a, a, b));

    MultiEnrollmentResponse body = resp.getBody();
    // 입력↔응답 1:1 매핑 보존 (dedup 안 함)
    assertThat(body.results()).hasSize(3);

    assertThat(body.results().get(0).courseId()).isEqualTo(a);
    assertThat(body.results().get(0).status()).isEqualTo("SUCCESS");

    assertThat(body.results().get(1).courseId()).isEqualTo(a);
    assertThat(body.results().get(1).status()).isEqualTo("FAILED");
    assertThat(body.results().get(1).errorCode()).isEqualTo("DUPLICATE_ENROLLMENT");

    assertThat(body.results().get(2).courseId()).isEqualTo(b);
    assertThat(body.results().get(2).status()).isEqualTo("SUCCESS");

    // summary
    assertThat(body.summary().total()).isEqualTo(3);
    assertThat(body.summary().succeeded()).isEqualTo(2);
    assertThat(body.summary().failed()).isEqualTo(1);

    // 카운터: a는 1만 증가 (중복은 차단됨), b는 1
    assertThat(courseRepository.findById(a).orElseThrow().getEnrollmentCount()).isEqualTo(1);
    assertThat(courseRepository.findById(b).orElseThrow().getEnrollmentCount()).isEqualTo(1);
    // 실제 enrollments 레코드 수도 2 (a 1개 + b 1개)
    assertThat(enrollmentRepository.count()).isEqualTo(2);
  }
}
