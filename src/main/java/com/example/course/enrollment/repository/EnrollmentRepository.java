package com.example.course.enrollment.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.course.enrollment.domain.Enrollment;

public interface EnrollmentRepository extends JpaRepository<Enrollment, Long> {

  boolean existsByUserIdAndCourseId(Long userId, Long courseId);
}
