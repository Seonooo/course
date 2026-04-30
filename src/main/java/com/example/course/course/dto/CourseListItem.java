package com.example.course.course.dto;

import java.time.Instant;

public record CourseListItem(
    Long id,
    String title,
    int price,
    int maxCapacity,
    int enrollmentCount,
    InstructorSummary instructor,
    Instant createdAt) {}
