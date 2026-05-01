package com.example.course.course.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record CreateCourseRequest(
    @NotBlank @Size(max = 100) String title,
    @NotNull @Positive Integer maxCapacity,
    @NotNull @PositiveOrZero Integer price) {

  public CreateCourseRequest {
    title = title == null ? null : title.trim();
  }
}
