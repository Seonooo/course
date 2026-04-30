package com.example.course.common.exception;

import java.util.Map;

public record ErrorResponse(String code, String message, Map<String, Object> details) {

  public static ErrorResponse of(String code, String message) {
    return new ErrorResponse(code, message, null);
  }

  public static ErrorResponse of(String code, String message, Map<String, Object> details) {
    return new ErrorResponse(code, message, details);
  }

  public static ErrorResponse from(DomainException e) {
    return new ErrorResponse(e.code(), e.getMessage(), e.getDetails());
  }
}
