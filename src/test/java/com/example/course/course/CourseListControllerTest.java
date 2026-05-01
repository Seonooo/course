package com.example.course.course;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.example.course.common.exception.GlobalExceptionHandler;
import com.example.course.course.controller.CourseController;
import com.example.course.course.service.CourseService;
import com.example.course.user.repository.UserRepository;

@WebMvcTest(CourseController.class)
@Import(GlobalExceptionHandler.class)
class CourseListControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private CourseService courseService;

  @MockitoBean private UserRepository userRepository;

  static Stream<Arguments> invalidParams() {
    return Stream.of(
        Arguments.of("음수 페이지", "?page=-1"),
        Arguments.of("size 0", "?size=0"),
        Arguments.of("size 101", "?size=101"),
        Arguments.of("미지원 sort", "?sort=unknown"),
        Arguments.of("page 정수 아님", "?page=abc"));
  }

  @DisplayName("[SC-COURSE-LIST-03] 페이지/정렬 파라미터 오류 → 400 INVALID_PAGE_PARAMETER")
  @ParameterizedTest(name = "{0}")
  @MethodSource("invalidParams")
  void list_파라미터_오류(String desc, String query) throws Exception {
    mockMvc
        .perform(get("/api/courses" + query))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_PAGE_PARAMETER"));
  }
}
