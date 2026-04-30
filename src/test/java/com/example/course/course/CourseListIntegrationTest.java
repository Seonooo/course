package com.example.course.course;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.IntStream;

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
import com.example.course.course.domain.Course;
import com.example.course.course.dto.CourseListItem;
import com.example.course.course.dto.CourseResponse;
import com.example.course.course.dto.CreateCourseRequest;
import com.example.course.course.repository.CourseRepository;
import com.example.course.user.domain.User;
import com.example.course.user.domain.UserType;
import com.example.course.user.dto.SignUpRequest;
import com.example.course.user.repository.UserRepository;
import com.example.course.user.service.UserService;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CourseListIntegrationTest {

  private static final ParameterizedTypeReference<PageResponse<CourseListItem>> PAGE_TYPE =
      new ParameterizedTypeReference<>() {};

  @Autowired private TestRestTemplate restTemplate;
  @Autowired private UserService userService;
  @Autowired private UserRepository userRepository;
  @Autowired private CourseRepository courseRepository;

  private Long instructorId;

  @BeforeEach
  void setup() {
    instructorId =
        userService
            .signUp(
                new SignUpRequest(
                    "김강사", "inst@x.com", "010-1111-1111", "Pass12", UserType.INSTRUCTOR))
            .id();
  }

  @AfterEach
  void cleanup() {
    courseRepository.deleteAll();
    userRepository.deleteAll();
  }

  private void registerCourse(String title, int maxCapacity, int price) {
    CreateCourseRequest req = new CreateCourseRequest(title, maxCapacity, price);
    HttpHeaders headers = new HttpHeaders();
    headers.set("X-User-Id", instructorId.toString());
    restTemplate.postForEntity(
        "/api/courses", new HttpEntity<>(req, headers), CourseResponse.class);
  }

  private ResponseEntity<PageResponse<CourseListItem>> getList(String query) {
    return restTemplate.exchange("/api/courses" + query, HttpMethod.GET, null, PAGE_TYPE);
  }

  @Test
  @DisplayName("[SC-COURSE-LIST-01] 파라미터 없이 호출 시 최근 등록순(recent) + 기본 페이지")
  void list_기본_정렬_recent() {
    registerCourse("A", 10, 1000);
    registerCourse("B", 10, 1000);
    registerCourse("C", 10, 1000);

    ResponseEntity<PageResponse<CourseListItem>> resp = getList("");

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(resp.getBody()).isNotNull();
    assertThat(resp.getBody().content())
        .extracting(CourseListItem::title)
        .containsExactly("C", "B", "A");
    assertThat(resp.getBody().page()).isZero();
    assertThat(resp.getBody().size()).isEqualTo(20);
    assertThat(resp.getBody().totalElements()).isEqualTo(3);
  }

  @Test
  @DisplayName("[SC-COURSE-LIST-02] 등록된 강의가 없을 때 빈 content + totalElements 0")
  void list_결과_없음() {
    ResponseEntity<PageResponse<CourseListItem>> resp = getList("");

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(resp.getBody()).isNotNull();
    assertThat(resp.getBody().content()).isEmpty();
    assertThat(resp.getBody().totalElements()).isZero();
    assertThat(resp.getBody().totalPages()).isZero();
  }

  @Test
  @DisplayName("[SC-COURSE-LIST-07] 1페이지당 20개 + totalPages 계산")
  void list_페이지당_20개() {
    IntStream.range(0, 25).forEach(i -> registerCourse("C" + i, 10, 1000));

    ResponseEntity<PageResponse<CourseListItem>> resp = getList("?page=0&size=20");

    assertThat(resp.getBody()).isNotNull();
    assertThat(resp.getBody().content()).hasSize(20);
    assertThat(resp.getBody().totalElements()).isEqualTo(25);
    assertThat(resp.getBody().totalPages()).isEqualTo(2);
  }

  @Test
  @DisplayName("[SC-COURSE-LIST-08] 마지막 페이지는 남은 항목만")
  void list_마지막_페이지() {
    IntStream.range(0, 25).forEach(i -> registerCourse("C" + i, 10, 1000));

    ResponseEntity<PageResponse<CourseListItem>> resp = getList("?page=1&size=20");

    assertThat(resp.getBody()).isNotNull();
    assertThat(resp.getBody().content()).hasSize(5);
    assertThat(resp.getBody().page()).isEqualTo(1);
  }

  @Test
  @DisplayName("[SC-COURSE-LIST-08-OOR] 데이터 범위를 벗어난 페이지는 빈 content + 200")
  void list_범위_초과_페이지() {
    IntStream.range(0, 25).forEach(i -> registerCourse("C" + i, 10, 1000));

    ResponseEntity<PageResponse<CourseListItem>> resp = getList("?page=99&size=20");

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(resp.getBody()).isNotNull();
    assertThat(resp.getBody().content()).isEmpty();
    assertThat(resp.getBody().totalElements()).isEqualTo(25);
  }

  @Test
  @DisplayName(
      "[SC-COURSE-LIST-09] 응답 항목은 PRD 5가지 정보 포함 (title/price/instructor.name/enrollmentCount/maxCapacity)")
  void list_응답_필수_필드_5개() {
    registerCourse("스프링 입문", 10, 50000);

    ResponseEntity<PageResponse<CourseListItem>> resp = getList("");

    assertThat(resp.getBody()).isNotNull();
    CourseListItem item = resp.getBody().content().get(0);
    assertThat(item.title()).isEqualTo("스프링 입문");
    assertThat(item.price()).isEqualTo(50000);
    assertThat(item.instructor().name()).isEqualTo("김강사");
    assertThat(item.enrollmentCount()).isZero();
    assertThat(item.maxCapacity()).isEqualTo(10);
  }

  @Test
  @DisplayName("[SC-COURSE-LIST-TIEBREAKER-02] 동률 강의 25개 페이지네이션 시 중복·누락 없음")
  void list_페이지네이션_동률_중복_누락_없음() {
    IntStream.range(0, 25).forEach(i -> registerCourse("C" + i, 10, 1000));

    ResponseEntity<PageResponse<CourseListItem>> p0 = getList("?sort=popular&page=0&size=10");
    ResponseEntity<PageResponse<CourseListItem>> p1 = getList("?sort=popular&page=1&size=10");
    ResponseEntity<PageResponse<CourseListItem>> p2 = getList("?sort=popular&page=2&size=10");

    java.util.Set<Long> ids = new java.util.HashSet<>();
    p0.getBody().content().forEach(it -> ids.add(it.id()));
    p1.getBody().content().forEach(it -> ids.add(it.id()));
    p2.getBody().content().forEach(it -> ids.add(it.id()));

    assertThat(ids).hasSize(25);
    assertThat(p0.getBody().content()).hasSize(10);
    assertThat(p1.getBody().content()).hasSize(10);
    assertThat(p2.getBody().content()).hasSize(5);
  }

  @Test
  @DisplayName("[SC-COURSE-LIST-COMBO-01] 정렬과 페이지네이션 결합")
  void list_정렬과_페이지네이션_결합() {
    User instructor = userRepository.findById(instructorId).orElseThrow();
    IntStream.range(0, 50)
        .forEach(
            i ->
                courseRepository.save(
                    Course.builder()
                        .title("C" + i)
                        .maxCapacity(10)
                        .price(1000)
                        .enrollmentCount(i) // 0, 1, ..., 49
                        .instructor(instructor)
                        .createdAt(java.time.Instant.now())
                        .build()));

    ResponseEntity<PageResponse<CourseListItem>> resp = getList("?sort=popular&page=1&size=10");

    assertThat(resp.getBody()).isNotNull();
    assertThat(resp.getBody().content()).hasSize(10);
    // 11~20위는 enrollmentCount 39~30
    assertThat(resp.getBody().content())
        .extracting(CourseListItem::enrollmentCount)
        .containsExactly(39, 38, 37, 36, 35, 34, 33, 32, 31, 30);
  }
}
