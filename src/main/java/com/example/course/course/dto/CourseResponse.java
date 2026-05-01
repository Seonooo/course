package com.example.course.course.dto;

import java.time.Instant;

import com.example.course.course.domain.Course;

public record CourseResponse(
    Long id,
    String title,
    int maxCapacity,
    int price,
    int enrollmentCount,
    InstructorSummary instructor,
    Instant createdAt) {

  public static CourseResponse from(Course course) {
    return new CourseResponse(
        course.getId(),
        course.getTitle(),
        course.getMaxCapacity(),
        course.getPrice(),
        course.getEnrollmentCount(),
        new InstructorSummary(course.getInstructor().getId(), course.getInstructor().getName()),
        course.getCreatedAt());
  }
}
