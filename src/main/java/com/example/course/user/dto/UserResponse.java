package com.example.course.user.dto;

import java.time.Instant;

import com.example.course.user.domain.User;
import com.example.course.user.domain.UserType;

public record UserResponse(
    Long id, String name, String email, UserType userType, Instant createdAt) {

  public static UserResponse from(User user) {
    return new UserResponse(
        user.getId(), user.getName(), user.getEmail(), user.getUserType(), user.getCreatedAt());
  }
}
