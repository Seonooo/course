package com.example.course.enrollment.dto;

import java.util.LinkedHashSet;
import java.util.List;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record EnrollmentRequest(@NotEmpty @Size(max = 50) List<@NotNull Long> courseIds) {

  public EnrollmentRequest {
    if (courseIds != null) {
      courseIds = List.copyOf(new LinkedHashSet<>(courseIds));
    }
  }
}
