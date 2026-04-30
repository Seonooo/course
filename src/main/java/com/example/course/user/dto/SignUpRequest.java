package com.example.course.user.dto;

import java.util.Locale;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.example.course.user.domain.UserType;

public record SignUpRequest(
    @NotBlank @Size(max = 50) String name,
    @NotBlank @Email @Size(max = 254) String email,
    @NotBlank @Pattern(regexp = "^01[016-9]-?\\d{3,4}-?\\d{4}$", message = "휴대폰 번호 형식이 올바르지 않습니다.")
        String phone,
    @NotBlank String password,
    @NotNull UserType userType) {

  public SignUpRequest {
    name = name == null ? null : name.trim();
    email = email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    phone = phone == null ? null : phone.trim();
  }
}
