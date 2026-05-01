package com.example.course.enrollment;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.example.course.common.auth.LoginUserArgumentResolver;
import com.example.course.common.config.WebConfig;
import com.example.course.common.exception.GlobalExceptionHandler;
import com.example.course.common.idempotency.IdempotencyService;
import com.example.course.enrollment.controller.EnrollmentController;
import com.example.course.enrollment.dto.EnrollmentSummary;
import com.example.course.enrollment.dto.MultiEnrollmentResponse;
import com.example.course.enrollment.service.EnrollmentService;
import com.example.course.user.repository.UserRepository;

@WebMvcTest(EnrollmentController.class)
@Import({GlobalExceptionHandler.class, WebConfig.class, LoginUserArgumentResolver.class})
class EnrollmentControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private EnrollmentService enrollmentService;

  @MockitoBean private IdempotencyService idempotencyService;

  @MockitoBean private UserRepository userRepository;

  private void authPass() {
    when(userRepository.existsById(anyLong())).thenReturn(true);
    when(enrollmentService.enroll(anyLong(), any()))
        .thenReturn(
            new MultiEnrollmentResponse(java.util.List.of(), new EnrollmentSummary(0, 0, 0)));
  }

  static Stream<Arguments> invalidInputs() {
    return Stream.of(
        Arguments.of("courseIds 누락", "{}"),
        Arguments.of("courseIds 빈 배열", "{\"courseIds\":[]}"),
        Arguments.of("0 포함", "{\"courseIds\":[100, 0]}"),
        Arguments.of("음수 포함", "{\"courseIds\":[100, -1]}"),
        Arguments.of("null 포함", "{\"courseIds\":[100, null]}"));
  }

  @DisplayName("[SC-ENROLL-03] 입력 검증 실패 → 400 INVALID_REQUEST")
  @ParameterizedTest(name = "{0}")
  @MethodSource("invalidInputs")
  void enroll_입력_검증_실패(String desc, String body) throws Exception {
    authPass();
    mockMvc
        .perform(
            post("/api/enrollments")
                .header("X-User-Id", "1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
  }

  static Stream<Arguments> authFailures() {
    return Stream.of(
        Arguments.of("헤더 누락", null, "MISSING"),
        Arguments.of("빈 문자열", "", "INVALID_FORMAT"),
        Arguments.of("정수 아님 (abc)", "abc", "INVALID_FORMAT"),
        Arguments.of("음수 (-1)", "-1", "INVALID_FORMAT"),
        Arguments.of("0", "0", "INVALID_FORMAT"),
        Arguments.of("미존재 ID (999999)", "999999", "USER_NOT_FOUND"));
  }

  @DisplayName("[SC-ENROLL-04] X-User-Id 인증 실패 → 401 UNAUTHORIZED + details.reason")
  @ParameterizedTest(name = "{0}")
  @MethodSource("authFailures")
  void enroll_X_User_Id_인증_실패(String desc, String headerValue, String expectedReason)
      throws Exception {
    when(userRepository.existsById(anyLong())).thenReturn(false);

    String body = "{\"courseIds\":[1]}";
    MockHttpServletRequestBuilder req =
        post("/api/enrollments").contentType(MediaType.APPLICATION_JSON).content(body);
    if (headerValue != null) {
      req = req.header("X-User-Id", headerValue);
    }
    mockMvc
        .perform(req)
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
        .andExpect(jsonPath("$.details.reason").value(expectedReason));
  }
}
