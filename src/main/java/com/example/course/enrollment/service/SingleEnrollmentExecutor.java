package com.example.course.enrollment.service;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.example.course.course.domain.Course;
import com.example.course.course.repository.CourseRepository;
import com.example.course.enrollment.domain.Enrollment;
import com.example.course.enrollment.domain.EnrollmentResult;
import com.example.course.enrollment.repository.EnrollmentRepository;
import com.example.course.user.domain.User;
import com.example.course.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class SingleEnrollmentExecutor {

  private final CourseRepository courseRepository;
  private final UserRepository userRepository;
  private final EnrollmentRepository enrollmentRepository;

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public EnrollmentResult enrollOne(Long userId, Long courseId) {
    Course course = courseRepository.findById(courseId).orElse(null);
    if (course == null) {
      return new EnrollmentResult.Failure(
          courseId, "COURSE_NOT_FOUND", "강의를 찾을 수 없습니다: " + courseId);
    }

    if (enrollmentRepository.existsByUserIdAndCourseId(userId, courseId)) {
      return new EnrollmentResult.Failure(courseId, "DUPLICATE_ENROLLMENT", "이미 신청한 강의입니다.");
    }

    int affected = courseRepository.increaseEnrollmentCount(courseId);
    if (affected == 0) {
      return new EnrollmentResult.Failure(courseId, "COURSE_FULL", "정원이 초과되었습니다.");
    }

    User user = userRepository.getReferenceById(userId);
    Enrollment saved = enrollmentRepository.save(Enrollment.create(user, course));
    return new EnrollmentResult.Success(courseId, saved.getId(), saved.getEnrolledAt());
  }
}
