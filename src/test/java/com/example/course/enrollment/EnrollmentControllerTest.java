package com.example.course.enrollment;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.stream.Stream;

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

  @BeforeEach
  void authPass() {
    when(userRepository.existsById(anyLong())).thenReturn(true);
    when(enrollmentService.enroll(anyLong(), any()))
        .thenReturn(
            new MultiEnrollmentResponse(java.util.List.of(), new EnrollmentSummary(0, 0, 0)));
  }

  static Stream<Arguments> invalidInputs() {
    return Stream.of(
        Arguments.of("courseIds 누락", "{}"), Arguments.of("courseIds 빈 배열", "{\"courseIds\":[]}"));
  }

  @DisplayName("[SC-ENROLL-03] 입력 검증 실패 → 400 INVALID_REQUEST")
  @ParameterizedTest(name = "{0}")
  @MethodSource("invalidInputs")
  void enroll_입력_검증_실패(String desc, String body) throws Exception {
    mockMvc
        .perform(
            post("/api/enrollments")
                .header("X-User-Id", "1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
  }

  @Test
  @DisplayName("[SC-ENROLL-04] X-User-Id 누락 → 401 UNAUTHORIZED")
  void enroll_X_User_Id_누락() throws Exception {
    String body = "{\"courseIds\":[1]}";
    mockMvc
        .perform(post("/api/enrollments").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
  }
}
