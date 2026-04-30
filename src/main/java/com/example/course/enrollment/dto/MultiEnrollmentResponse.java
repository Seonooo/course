package com.example.course.enrollment.dto;

import java.util.List;

import com.example.course.enrollment.domain.EnrollmentResult;

public record MultiEnrollmentResponse(
    List<EnrollmentItemResponse> results, EnrollmentSummary summary) {

  public static MultiEnrollmentResponse from(List<EnrollmentResult> results) {
    List<EnrollmentItemResponse> items =
        results.stream().map(EnrollmentItemResponse::from).toList();
    int succeeded =
        (int) results.stream().filter(r -> r instanceof EnrollmentResult.Success).count();
    int failed = results.size() - succeeded;
    return new MultiEnrollmentResponse(
        items, new EnrollmentSummary(results.size(), succeeded, failed));
  }
}
