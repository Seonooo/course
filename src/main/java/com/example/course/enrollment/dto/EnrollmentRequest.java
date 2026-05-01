package com.example.course.enrollment.dto;

import java.util.List;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record EnrollmentRequest(@NotEmpty @Size(max = 50) List<@NotNull @Positive Long> courseIds) {
  // 중복 허용 — 첫 건 SUCCESS, 나머지 DUPLICATE_ENROLLMENT (DB 유니크 제약이 자연 방어).
  // 입력↔응답 1:1 매핑 보존을 위해 dedup 안 함.
}
