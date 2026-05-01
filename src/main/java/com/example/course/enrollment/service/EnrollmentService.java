package com.example.course.enrollment.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import com.example.course.enrollment.domain.EnrollmentResult;
import com.example.course.enrollment.dto.MultiEnrollmentResponse;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class EnrollmentService {

  private final SingleEnrollmentExecutor executor;

  public MultiEnrollmentResponse enroll(Long userId, List<Long> courseIds) {
    List<EnrollmentResult> results = new ArrayList<>(courseIds.size());
    for (Long courseId : courseIds) {
      try {
        results.add(executor.enrollOne(userId, courseId));
      } catch (DataIntegrityViolationException e) {
        // race로 인한 UNIQUE 위반 — REQUIRES_NEW 트랜잭션은 자동 롤백됨 (카운터 +1 함께 롤백)
        results.add(
            new EnrollmentResult.Failure(courseId, "DUPLICATE_ENROLLMENT", "이미 신청한 강의입니다."));
      }
    }
    return MultiEnrollmentResponse.from(results);
  }
}
