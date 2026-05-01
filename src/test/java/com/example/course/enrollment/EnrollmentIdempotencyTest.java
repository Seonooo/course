package com.example.course.enrollment;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.example.course.common.idempotency.IdempotencyKeyEntity;
import com.example.course.common.idempotency.IdempotencyKeyRepository;
import com.example.course.common.idempotency.IdempotencyPolicy;
import com.example.course.common.idempotency.IdempotencyService;
import com.example.course.common.idempotency.IdempotencyStatus;
import com.example.course.course.dto.CourseResponse;
import com.example.course.course.dto.CreateCourseRequest;
import com.example.course.course.repository.CourseRepository;
import com.example.course.enrollment.dto.EnrollmentRequest;
import com.example.course.enrollment.repository.EnrollmentRepository;
import com.example.course.user.domain.UserType;
import com.example.course.user.dto.SignUpRequest;
import com.example.course.user.repository.UserRepository;
import com.example.course.user.service.UserService;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EnrollmentIdempotencyTest {

  private static final String IDEM_KEY = "abc-123";
  private static final String API_URL = "/api/enrollments";
  private static final String API_METHOD = "POST";

  @Autowired private TestRestTemplate restTemplate;
  @Autowired private UserService userService;
  @Autowired private UserRepository userRepository;
  @Autowired private CourseRepository courseRepository;
  @Autowired private EnrollmentRepository enrollmentRepository;
  @Autowired private IdempotencyKeyRepository idempotencyKeyRepository;
  @Autowired private IdempotencyService idempotencyService;

  private Long instructorId;
  private Long studentId;
  private Long courseId;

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
    HttpHeaders h = new HttpHeaders();
    h.set("X-User-Id", instructorId.toString());
    courseId =
        restTemplate
            .postForEntity(
                "/api/courses",
                new HttpEntity<>(new CreateCourseRequest("c", 10, 0), h),
                CourseResponse.class)
            .getBody()
            .id();
  }

  @AfterEach
  void cleanup() {
    idempotencyKeyRepository.deleteAll();
    enrollmentRepository.deleteAll();
    courseRepository.deleteAll();
    userRepository.deleteAll();
  }

  private HttpHeaders headers(String idemKey) {
    HttpHeaders h = new HttpHeaders();
    h.set("X-User-Id", studentId.toString());
    if (idemKey != null) {
      h.set("Idempotency-Key", idemKey);
    }
    h.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
    return h;
  }

  private ResponseEntity<String> enroll(String idemKey, List<Long> ids) {
    return restTemplate.postForEntity(
        API_URL, new HttpEntity<>(new EnrollmentRequest(ids), headers(idemKey)), String.class);
  }

  @Test
  @DisplayName("[SC-ENROLL-IDEMPOTENT-01] 동일 키 + 동일 본문 재요청 → 첫 응답 그대로 반환, DB 변경 없음")
  void enroll_동일_키_재요청_캐시_반환() {
    ResponseEntity<String> first = enroll(IDEM_KEY, List.of(courseId));
    int firstCount = courseRepository.findById(courseId).orElseThrow().getEnrollmentCount();

    ResponseEntity<String> second = enroll(IDEM_KEY, List.of(courseId));

    assertThat(first.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(second.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(second.getBody()).isEqualTo(first.getBody());
    assertThat(courseRepository.findById(courseId).orElseThrow().getEnrollmentCount())
        .isEqualTo(firstCount);
    assertThat(enrollmentRepository.count()).isEqualTo(1);
  }

  static Stream<Arguments> mismatchCases() {
    return Stream.of(
        Arguments.of("강의 ID 다름", "FIRST_ONLY", "OTHER_ONLY"),
        Arguments.of("순서만 다름 (byte-equal 비교)", "BOTH_ORDER1", "BOTH_ORDER2"),
        Arguments.of("길이 다름", "FIRST_ONLY", "FIRST_PLUS_OTHER"));
  }

  @DisplayName("[SC-ENROLL-IDEMPOTENT-02] 동일 키 + 다른 본문 → 422 (byte-equal 비교)")
  @ParameterizedTest(name = "{0}")
  @MethodSource("mismatchCases")
  void enroll_동일_키_다른_본문_422(String desc, String firstSpec, String secondSpec) {
    HttpHeaders h = new HttpHeaders();
    h.set("X-User-Id", instructorId.toString());
    Long otherCourse =
        restTemplate
            .postForEntity(
                "/api/courses",
                new HttpEntity<>(new CreateCourseRequest("c2", 10, 0), h),
                CourseResponse.class)
            .getBody()
            .id();

    enroll(IDEM_KEY, idsFor(firstSpec, courseId, otherCourse));

    ResponseEntity<String> resp = enroll(IDEM_KEY, idsFor(secondSpec, courseId, otherCourse));

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    assertThat(resp.getBody()).contains("IDEMPOTENT_REQUEST_MISMATCH");
  }

  private static List<Long> idsFor(String spec, Long first, Long other) {
    return switch (spec) {
      case "FIRST_ONLY" -> List.of(first);
      case "OTHER_ONLY" -> List.of(other);
      case "BOTH_ORDER1" -> List.of(first, other);
      case "BOTH_ORDER2" -> List.of(other, first);
      case "FIRST_PLUS_OTHER" -> List.of(first, other);
      default -> throw new IllegalArgumentException(spec);
    };
  }

  @Test
  @DisplayName(
      "[SC-ENROLL-IDEMPOTENT-03] 처리 중(IN_PROGRESS) 동일 키 재요청 → 409 IDEMPOTENT_REQUEST_PROCESSING")
  void enroll_처리중_재요청_409() {
    // 사전에 IN_PROGRESS 레코드 직접 삽입 (실제 처리 중 상황 모사)
    idempotencyKeyRepository.saveAndFlush(
        IdempotencyKeyEntity.builder()
            .userId(studentId)
            .idempotencyKey(IDEM_KEY)
            .requestUrl(API_URL)
            .httpMethod(API_METHOD)
            .requestHash("any-hash")
            .status(IdempotencyStatus.IN_PROGRESS)
            .createdAt(Instant.now())
            .build());

    ResponseEntity<String> resp = enroll(IDEM_KEY, List.of(courseId));

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(resp.getBody()).contains("IDEMPOTENT_REQUEST_PROCESSING");
  }

  static Stream<Arguments> invalidIdemKeys() {
    return Stream.of(
        Arguments.of("빈 문자열", ""),
        Arguments.of("공백만", "   "),
        Arguments.of("공백 포함", "key with space"),
        Arguments.of("301자 초과", "x".repeat(301)));
  }

  @DisplayName("[SC-ENROLL-IDEMPOTENT-04] 멱등키 형식 오류 → 400 INVALID_IDEMPOTENCY_KEY")
  @ParameterizedTest(name = "{0}")
  @MethodSource("invalidIdemKeys")
  void enroll_멱등키_형식_오류(String desc, String key) {
    ResponseEntity<String> resp = enroll(key, List.of(courseId));

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(resp.getBody()).contains("INVALID_IDEMPOTENCY_KEY");
  }

  @Test
  @DisplayName("[SC-ENROLL-IDEMPOTENT-05] TTL 만료 후 동일 키 재사용 → 새로 처리 (lazy 검증)")
  void enroll_TTL_만료_후_재처리() {
    // 25시간 전 COMPLETED 레코드 직접 삽입
    Instant longAgo = Instant.now().minus(Duration.ofHours(25));
    idempotencyKeyRepository.saveAndFlush(
        IdempotencyKeyEntity.builder()
            .userId(studentId)
            .idempotencyKey(IDEM_KEY)
            .requestUrl(API_URL)
            .httpMethod(API_METHOD)
            .requestHash("old-hash")
            .status(IdempotencyStatus.COMPLETED)
            .responseStatus(200)
            .responseBody("{\"stale\":true}")
            .createdAt(longAgo)
            .completedAt(longAgo)
            .build());

    ResponseEntity<String> resp = enroll(IDEM_KEY, List.of(courseId));

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(resp.getBody()).doesNotContain("\"stale\":true");
    assertThat(resp.getBody()).contains("SUCCESS");
    assertThat(enrollmentRepository.count()).isEqualTo(1);
  }

  @Test
  @DisplayName("[SC-ENROLL-IDEMPOTENT-06] IN_PROGRESS 30초 초과 → stale 처리 후 새 처리")
  void enroll_IN_PROGRESS_30초_초과_stale_처리() {
    // 31초 전 IN_PROGRESS 레코드 (서버 크래시 등으로 stale)
    Instant longAgo = Instant.now().minus(Duration.ofSeconds(31));
    idempotencyKeyRepository.saveAndFlush(
        IdempotencyKeyEntity.builder()
            .userId(studentId)
            .idempotencyKey(IDEM_KEY)
            .requestUrl(API_URL)
            .httpMethod(API_METHOD)
            .requestHash("any-hash")
            .status(IdempotencyStatus.IN_PROGRESS)
            .createdAt(longAgo)
            .build());

    ResponseEntity<String> resp = enroll(IDEM_KEY, List.of(courseId));

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(resp.getBody()).contains("SUCCESS");
    assertThat(enrollmentRepository.count()).isEqualTo(1);
  }

  @Test
  @DisplayName(
      "[SC-ENROLL-IDEMPOTENT-LARGE-01] 응답 16KB 초과 → 캐시 미적용. 동일 키 재요청 시 R3(DB 유니크)로 DUPLICATE 방어")
  void enroll_응답_16KB_초과_캐시_미적용_R3_방어() {
    // 1차: 정상 enroll (멱등키 없이) → enrollment_count = 1
    HttpHeaders h = new HttpHeaders();
    h.set("X-User-Id", studentId.toString());
    h.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
    restTemplate.postForEntity(
        API_URL, new HttpEntity<>(new EnrollmentRequest(List.of(courseId)), h), String.class);
    assertThat(courseRepository.findById(courseId).orElseThrow().getEnrollmentCount()).isEqualTo(1);
    assertThat(enrollmentRepository.count()).isEqualTo(1);

    // 16KB+ 응답이 발생하는 상황 시뮬레이션 — IdempotencyService.complete 직접 호출.
    // 정책상 미캐시 → 레코드 삭제됨.
    idempotencyService.precheck(studentId, IDEM_KEY, API_URL, API_METHOD, "any-hash");
    String bigBody = "x".repeat(IdempotencyPolicy.RESPONSE_BODY_MAX_BYTES + 1);
    idempotencyService.complete(studentId, IDEM_KEY, API_URL, API_METHOD, 200, bigBody);
    assertThat(idempotencyKeyRepository.count()).isZero();

    // 2차: 같은 키로 동일 본문 재요청 → 캐시 없으므로 신규 처리.
    // 그러나 R3(DB 유니크 (user_id, course_id))가 이미 1차 신청을 막아 DUPLICATE_ENROLLMENT.
    ResponseEntity<String> resp = enroll(IDEM_KEY, List.of(courseId));

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(resp.getBody()).contains("DUPLICATE_ENROLLMENT");
    // enrollment_count·레코드 변동 없음 — 정합성 유지
    assertThat(courseRepository.findById(courseId).orElseThrow().getEnrollmentCount()).isEqualTo(1);
    assertThat(enrollmentRepository.count()).isEqualTo(1);
  }
}
