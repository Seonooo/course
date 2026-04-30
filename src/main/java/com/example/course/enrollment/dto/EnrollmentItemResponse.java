package com.example.course.enrollment.dto;

import java.time.Instant;

import com.example.course.enrollment.domain.EnrollmentResult;
import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record EnrollmentItemResponse(
    Long courseId,
    String status,
    Long enrollmentId,
    Instant enrolledAt,
    String errorCode,
    String message) {

  public static EnrollmentItemResponse from(EnrollmentResult result) {
    return switch (result) {
      case EnrollmentResult.Success s ->
          new EnrollmentItemResponse(
              s.courseId(), "SUCCESS", s.enrollmentId(), s.enrolledAt(), null, null);
      case EnrollmentResult.Failure f ->
          new EnrollmentItemResponse(
              f.courseId(), "FAILED", null, null, f.errorCode(), f.message());
    };
  }
}
