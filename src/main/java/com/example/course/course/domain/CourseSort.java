package com.example.course.course.domain;

import org.springframework.data.domain.Sort;

public enum CourseSort {
  RECENT,
  POPULAR,
  RATE;

  public static CourseSort from(String value) {
    if (value == null || value.isBlank()) return RECENT;
    return CourseSort.valueOf(value.toUpperCase());
  }

  public Sort sortObject() {
    return switch (this) {
      case RECENT -> Sort.by(Sort.Direction.DESC, "createdAt");
      case POPULAR -> Sort.by(Sort.Direction.DESC, "enrollmentCount");
      case RATE -> Sort.unsorted();
    };
  }
}
