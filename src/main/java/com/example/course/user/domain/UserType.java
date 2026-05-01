package com.example.course.user.domain;

public enum UserType {
  STUDENT,
  INSTRUCTOR;

  public boolean canCreateCourse() {
    return this == INSTRUCTOR;
  }
}
