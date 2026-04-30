package com.example.course.course;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.stream.Stream;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.example.course.common.auth.LoginUserArgumentResolver;
import com.example.course.common.config.WebConfig;
import com.example.course.common.exception.GlobalExceptionHandler;
import com.example.course.course.controller.CourseController;
import com.example.course.course.dto.CourseResponse;
import com.example.course.course.dto.InstructorSummary;
import com.example.course.course.service.CourseService;
import com.example.course.user.repository.UserRepository;

@WebMvcTest(CourseController.class)
@Import({GlobalExceptionHandler.class, WebConfig.class, LoginUserArgumentResolver.class})
class CourseRegisterControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private CourseService courseService;

  @MockitoBean private UserRepository userRepository;

  @BeforeEach
  void authPass() {
    when(userRepository.existsById(anyLong())).thenReturn(true);
  }

  @Test
  @DisplayName("강의 등록 정상 응답 — 슬라이스 (서비스 mock)")
  void register_정상_응답_형식() throws Exception {
    when(courseService.createCourse(anyLong(), any()))
        .thenReturn(
            new CourseResponse(
                100L,
                "스프링 입문",
                10,
                50000,
                0,
                new InstructorSummary(1L, "김강사"),
                Instant.parse("2026-04-30T10:15:30Z")));
    String body = "{\"title\":\"스프링 입문\",\"maxCapacity\":10,\"price\":50000}";
    mockMvc
        .perform(
            post("/api/courses")
                .header("X-User-Id", "1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(100))
        .andExpect(jsonPath("$.title").value("스프링 입문"))
        .andExpect(jsonPath("$.enrollmentCount").value(0))
        .andExpect(jsonPath("$.instructor.id").value(1))
        .andExpect(jsonPath("$.instructor.name").value("김강사"));
  }

  static Stream<Arguments> invalidInputs() {
    String title101 = "a".repeat(101);
    return Stream.of(
        Arguments.of("title 누락", "{\"maxCapacity\":10,\"price\":50000}", "title"),
        Arguments.of(
            "title 101자 초과",
            "{\"title\":\"" + title101 + "\",\"maxCapacity\":10,\"price\":50000}",
            "title"),
        Arguments.of(
            "title trim 후 빈 문자열",
            "{\"title\":\"   \",\"maxCapacity\":10,\"price\":50000}",
            "title"),
        Arguments.of("maxCapacity 누락", "{\"title\":\"스프링\",\"price\":50000}", "maxCapacity"),
        Arguments.of("price 누락", "{\"title\":\"스프링\",\"maxCapacity\":10}", "price"),
        Arguments.of(
            "maxCapacity 0",
            "{\"title\":\"스프링\",\"maxCapacity\":0,\"price\":50000}",
            "maxCapacity"),
        Arguments.of(
            "maxCapacity 음수",
            "{\"title\":\"스프링\",\"maxCapacity\":-1,\"price\":50000}",
            "maxCapacity"),
        Arguments.of("price 음수", "{\"title\":\"스프링\",\"maxCapacity\":10,\"price\":-100}", "price"));
  }

  @DisplayName("[SC-COURSE-02] 입력 검증 실패 → 400 INVALID_REQUEST")
  @ParameterizedTest(name = "{0}")
  @MethodSource("invalidInputs")
  void register_입력_검증_실패(String desc, String body, String expectedField) throws Exception {
    mockMvc
        .perform(
            post("/api/courses")
                .header("X-User-Id", "1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
        .andExpect(
            jsonPath("$.details.violations[*].field").value(Matchers.hasItem(expectedField)));
  }

  @Test
  @DisplayName("[SC-COURSE-03] X-User-Id 헤더 누락 시 401 UNAUTHORIZED")
  void register_X_User_Id_누락() throws Exception {
    String body = "{\"title\":\"스프링\",\"maxCapacity\":10,\"price\":50000}";
    mockMvc
        .perform(post("/api/courses").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
  }
}
