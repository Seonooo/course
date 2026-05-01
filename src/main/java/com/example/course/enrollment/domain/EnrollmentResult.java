package com.example.course.enrollment.domain;

import java.time.Instant;

public sealed interface EnrollmentResult
    permits EnrollmentResult.Success, EnrollmentResult.Failure {

  Long courseId();

  record Success(Long courseId, Long enrollmentId, Instant enrolledAt)
      implements EnrollmentResult {}

  record Failure(Long courseId, String errorCode, String message) implements EnrollmentResult {}
}
