package com.example.course.course.controller;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.course.common.auth.LoginUser;
import com.example.course.common.dto.PageResponse;
import com.example.course.common.exception.InvalidPageParameterException;
import com.example.course.course.domain.CourseSort;
import com.example.course.course.dto.CourseListItem;
import com.example.course.course.dto.CourseResponse;
import com.example.course.course.dto.CreateCourseRequest;
import com.example.course.course.service.CourseService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(name = "Course", description = "강의 등록 및 목록 조회. 상세 명세: docs/api-spec.md §4.2~§4.3")
@RestController
@RequestMapping("/api/courses")
@RequiredArgsConstructor
public class CourseController {

  private static final int MAX_PAGE_SIZE = 100;

  private final CourseService courseService;

  @Operation(summary = "강의 등록 (강사 전용)")
  @PostMapping
  public ResponseEntity<CourseResponse> createCourse(
      @LoginUser Long userId, @Valid @RequestBody CreateCourseRequest request) {
    CourseResponse response = courseService.createCourse(userId, request);
    return ResponseEntity.status(HttpStatus.CREATED).body(response);
  }

  @Operation(summary = "강의 목록 조회 (페이지네이션·정렬)")
  @GetMapping
  public ResponseEntity<PageResponse<CourseListItem>> listCourses(
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(defaultValue = "recent") String sort) {
    if (page < 0) {
      throw new InvalidPageParameterException("page는 0 이상이어야 합니다.");
    }
    if (size < 1 || size > MAX_PAGE_SIZE) {
      throw new InvalidPageParameterException("size는 1~" + MAX_PAGE_SIZE + " 사이여야 합니다.");
    }
    CourseSort sortEnum;
    try {
      sortEnum = CourseSort.from(sort);
    } catch (IllegalArgumentException e) {
      throw new InvalidPageParameterException("지원하지 않는 정렬 옵션: " + sort);
    }
    return ResponseEntity.ok(courseService.getCourses(page, size, sortEnum));
  }
}
