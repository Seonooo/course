package com.example.course.user;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.stream.Stream;

import org.hamcrest.Matchers;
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

import com.example.course.common.exception.GlobalExceptionHandler;
import com.example.course.user.controller.UserController;
import com.example.course.user.domain.UserType;
import com.example.course.user.dto.UserResponse;
import com.example.course.user.repository.UserRepository;
import com.example.course.user.service.UserService;

@WebMvcTest(UserController.class)
@Import(GlobalExceptionHandler.class)
class UserSignUpControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private UserService userService;

  @MockitoBean private UserRepository userRepository;

  @Test
  @DisplayName("[SC-USER-01] 정상 가입 시 201 + UserResponse")
  void signUp_정상_가입_응답_형식() throws Exception {
    when(userService.signUp(any()))
        .thenReturn(
            new UserResponse(
                1L,
                "홍길동",
                "hong@example.com",
                UserType.STUDENT,
                Instant.parse("2026-04-30T10:15:30Z")));
    String body =
        """
        {"name":"홍길동","email":"hong@example.com","phone":"010-1234-5678","password":"Pass12","userType":"STUDENT"}
        """;
    mockMvc
        .perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value(1))
        .andExpect(jsonPath("$.name").value("홍길동"))
        .andExpect(jsonPath("$.email").value("hong@example.com"))
        .andExpect(jsonPath("$.userType").value("STUDENT"))
        .andExpect(jsonPath("$.password").doesNotExist())
        .andExpect(jsonPath("$.phone").doesNotExist());
  }

  static Stream<Arguments> invalidInputs() {
    String name51 = "a".repeat(51);
    String email255LocalPart = "a".repeat(250);
    return Stream.of(
        Arguments.of(
            "name 누락",
            """
            {"email":"hong@example.com","phone":"010-1234-5678","password":"Pass12","userType":"STUDENT"}
            """,
            "name"),
        Arguments.of(
            "name 51자 초과",
            """
            {"name":"%s","email":"hong@example.com","phone":"010-1234-5678","password":"Pass12","userType":"STUDENT"}
            """
                .formatted(name51),
            "name"),
        Arguments.of(
            "name trim 후 빈 문자열",
            """
            {"name":"   ","email":"hong@example.com","phone":"010-1234-5678","password":"Pass12","userType":"STUDENT"}
            """,
            "name"),
        Arguments.of(
            "email 형식 오류",
            """
            {"name":"홍길동","email":"not-an-email","phone":"010-1234-5678","password":"Pass12","userType":"STUDENT"}
            """,
            "email"),
        Arguments.of(
            "email 누락",
            """
            {"name":"홍길동","phone":"010-1234-5678","password":"Pass12","userType":"STUDENT"}
            """,
            "email"),
        Arguments.of(
            "email 255자 초과",
            """
            {"name":"홍길동","email":"%s@example.com","phone":"010-1234-5678","password":"Pass12","userType":"STUDENT"}
            """
                .formatted(email255LocalPart),
            "email"),
        Arguments.of(
            "phone 형식 오류",
            """
            {"name":"홍길동","email":"hong@example.com","phone":"abcd","password":"Pass12","userType":"STUDENT"}
            """,
            "phone"),
        Arguments.of(
            "phone 누락",
            """
            {"name":"홍길동","email":"hong@example.com","password":"Pass12","userType":"STUDENT"}
            """,
            "phone"));
  }

  @DisplayName("[SC-USER-02] 입력 검증 실패 → 400 INVALID_REQUEST")
  @ParameterizedTest(name = "{0}")
  @MethodSource("invalidInputs")
  void signUp_입력_검증_실패(String desc, String body, String expectedField) throws Exception {
    mockMvc
        .perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
        .andExpect(
            jsonPath("$.details.violations[*].field").value(Matchers.hasItem(expectedField)));
  }
}
