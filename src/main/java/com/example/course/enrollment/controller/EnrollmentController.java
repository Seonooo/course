package com.example.course.enrollment.controller;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.course.common.auth.LoginUser;
import com.example.course.enrollment.dto.EnrollmentRequest;
import com.example.course.enrollment.dto.MultiEnrollmentResponse;
import com.example.course.enrollment.service.EnrollmentService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/enrollments")
@RequiredArgsConstructor
public class EnrollmentController {

  private final EnrollmentService enrollmentService;

  @PostMapping
  public ResponseEntity<MultiEnrollmentResponse> enroll(
      @LoginUser Long userId, @Valid @RequestBody EnrollmentRequest request) {
    return ResponseEntity.ok(enrollmentService.enroll(userId, request.courseIds()));
  }
}
