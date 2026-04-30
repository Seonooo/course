package com.example.course.common.exception;

import org.springframework.http.HttpStatus;

public class CourseNotFoundException extends DomainException {

  public CourseNotFoundException(Long courseId) {
    super("강의를 찾을 수 없습니다: " + courseId);
  }

  @Override
  public String code() {
    return "COURSE_NOT_FOUND";
  }

  @Override
  public HttpStatus httpStatus() {
    return HttpStatus.NOT_FOUND;
  }
}
