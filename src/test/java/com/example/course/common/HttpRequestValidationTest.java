package com.example.course.common;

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

import com.example.course.common.exception.GlobalExceptionHandler;
import com.example.course.user.controller.UserController;
import com.example.course.user.repository.UserRepository;
import com.example.course.user.service.UserService;

@WebMvcTest(UserController.class)
@Import(GlobalExceptionHandler.class)
class HttpRequestValidationTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private UserService userService;

  @MockitoBean private UserRepository userRepository;

  private static final String VALID_BODY =
      "{\"name\":\"홍길동\",\"email\":\"hong@example.com\",\"phone\":\"010-1234-5678\","
          + "\"password\":\"Pass12\",\"userType\":\"STUDENT\"}";

  static Stream<Arguments> unsupportedContentTypes() {
    return Stream.of(
        Arguments.of("text/plain", MediaType.TEXT_PLAIN_VALUE),
        Arguments.of("application/xml", MediaType.APPLICATION_XML_VALUE));
  }

  @DisplayName("[SC-COMMON-CONTENT-TYPE-01] 미지원 Content-Type → 415")
  @ParameterizedTest(name = "{0}")
  @MethodSource("unsupportedContentTypes")
  void request_미지원_Content_Type_415(String desc, String contentType) throws Exception {
    mockMvc
        .perform(post("/api/users").contentType(contentType).content(VALID_BODY))
        .andExpect(status().isUnsupportedMediaType())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
        .andExpect(jsonPath("$.details.reason").value("UNSUPPORTED_MEDIA_TYPE"));
  }

  @DisplayName("[SC-COMMON-CONTENT-TYPE-01] Content-Type 헤더 누락 → 415")
  @org.junit.jupiter.api.Test
  void request_Content_Type_누락_415() throws Exception {
    MockHttpServletRequestBuilder req = post("/api/users").content(VALID_BODY);
    mockMvc
        .perform(req)
        .andExpect(status().isUnsupportedMediaType())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
        .andExpect(jsonPath("$.details.reason").value("UNSUPPORTED_MEDIA_TYPE"));
  }

  static Stream<Arguments> malformedBodies() {
    return Stream.of(
        Arguments.of("불완전 JSON", "{ \"name\": \"홍"),
        Arguments.of("따옴표 없는 JSON", "{ name: 홍길동 }"),
        Arguments.of("비-JSON", "not-a-json"));
  }

  @DisplayName("[SC-COMMON-MALFORMED-01] Malformed JSON → 400 + reason MALFORMED_BODY")
  @ParameterizedTest(name = "{0}")
  @MethodSource("malformedBodies")
  void request_본문_파싱_실패_400(String desc, String body) throws Exception {
    mockMvc
        .perform(post("/api/users").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
        .andExpect(jsonPath("$.details.reason").value("MALFORMED_BODY"));
  }

  @DisplayName("[SC-COMMON-MALFORMED-01] 빈 본문 → 400 + reason EMPTY_BODY")
  @org.junit.jupiter.api.Test
  void request_빈_본문_400() throws Exception {
    mockMvc
        .perform(post("/api/users").contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
        .andExpect(jsonPath("$.details.reason").value("EMPTY_BODY"));
  }
}
