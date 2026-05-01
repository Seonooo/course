package com.example.course.course;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.example.course.common.dto.PageResponse;
import com.example.course.course.dto.CourseListItem;
import com.example.course.course.dto.CourseResponse;
import com.example.course.course.dto.CreateCourseRequest;
import com.example.course.course.repository.CourseRepository;
import com.example.course.user.domain.UserType;
import com.example.course.user.dto.SignUpRequest;
import com.example.course.user.repository.UserRepository;
import com.example.course.user.service.UserService;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CourseRegisterIntegrationTest {

  @Autowired private TestRestTemplate restTemplate;
  @Autowired private UserService userService;
  @Autowired private UserRepository userRepository;
  @Autowired private CourseRepository courseRepository;

  private Long instructorId;
  private Long studentId;

  @BeforeEach
  void setup() {
    instructorId =
        userService
            .signUp(
                new SignUpRequest(
                    "김강사", "inst@x.com", "010-1111-1111", "Pass12", UserType.INSTRUCTOR))
            .id();
    studentId =
        userService
            .signUp(
                new SignUpRequest("이수강", "stu@x.com", "010-2222-2222", "Pass12", UserType.STUDENT))
            .id();
  }

  @AfterEach
  void cleanup() {
    courseRepository.deleteAll();
    userRepository.deleteAll();
  }

  private HttpEntity<CreateCourseRequest> withUser(CreateCourseRequest req, Long userId) {
    HttpHeaders headers = new HttpHeaders();
    headers.set("X-User-Id", userId.toString());
    return new HttpEntity<>(req, headers);
  }

  @Test
  @DisplayName("[SC-COURSE-01] 강사가 강의를 정상 등록 — 201 + 응답 필드 (강사 정보 포함)")
  void register_정상_등록() {
    CreateCourseRequest req = new CreateCourseRequest("스프링 입문", 10, 50000);
    ResponseEntity<CourseResponse> resp =
        restTemplate.postForEntity(
            "/api/courses", withUser(req, instructorId), CourseResponse.class);

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    CourseResponse body = resp.getBody();
    assertThat(body).isNotNull();
    assertThat(body.id()).isPositive();
    assertThat(body.title()).isEqualTo("스프링 입문");
    assertThat(body.maxCapacity()).isEqualTo(10);
    assertThat(body.price()).isEqualTo(50000);
    assertThat(body.enrollmentCount()).isZero();
    assertThat(body.instructor().id()).isEqualTo(instructorId);
    assertThat(body.instructor().name()).isEqualTo("김강사");
    assertThat(body.createdAt()).isNotNull();
  }

  @Test
  @DisplayName("[SC-COURSE-04] 수강생은 강의를 등록할 수 없다 → 403 FORBIDDEN")
  void register_수강생_권한_거부() {
    CreateCourseRequest req = new CreateCourseRequest("스프링", 10, 50000);
    ResponseEntity<String> resp =
        restTemplate.postForEntity("/api/courses", withUser(req, studentId), String.class);

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(resp.getBody()).contains("FORBIDDEN");
    assertThat(courseRepository.count()).isZero();
  }

  @Test
  @DisplayName("[SC-COURSE-05] 강의는 등록 즉시 강의 목록에 노출된다")
  void register_등록_즉시_목록에_노출() {
    CreateCourseRequest req = new CreateCourseRequest("스프링 입문", 10, 50000);
    restTemplate.postForEntity("/api/courses", withUser(req, instructorId), CourseResponse.class);

    ResponseEntity<PageResponse<CourseListItem>> listResp =
        restTemplate.exchange(
            "/api/courses",
            HttpMethod.GET,
            null,
            new ParameterizedTypeReference<PageResponse<CourseListItem>>() {});

    assertThat(listResp.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(listResp.getBody()).isNotNull();
    assertThat(listResp.getBody().content())
        .extracting(CourseListItem::title)
        .containsExactly("스프링 입문");
    assertThat(listResp.getBody().content().get(0).instructor().name()).isEqualTo("김강사");
  }

  @Test
  @DisplayName("[SC-COURSE-06] 강의 응답에 강사 정보(id, name) 포함")
  void register_응답에_강사_정보_포함() {
    CreateCourseRequest req = new CreateCourseRequest("JPA 마스터하기", 20, 80000);
    ResponseEntity<CourseResponse> resp =
        restTemplate.postForEntity(
            "/api/courses", withUser(req, instructorId), CourseResponse.class);

    assertThat(resp.getBody()).isNotNull();
    assertThat(resp.getBody().instructor()).isNotNull();
    assertThat(resp.getBody().instructor().id()).isEqualTo(instructorId);
    assertThat(resp.getBody().instructor().name()).isEqualTo("김강사");
  }

  @Test
  @DisplayName("[SC-COURSE-07] 가격 0원 강의 등록 가능")
  void register_가격_0원_허용() {
    CreateCourseRequest req = new CreateCourseRequest("무료 강의", 10, 0);
    ResponseEntity<CourseResponse> resp =
        restTemplate.postForEntity(
            "/api/courses", withUser(req, instructorId), CourseResponse.class);

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(resp.getBody()).isNotNull();
    assertThat(resp.getBody().price()).isZero();
  }
}
