package com.example.course.common.exception;

import org.springframework.http.HttpStatus;

public class PasswordPolicyViolationException extends DomainException {

  public PasswordPolicyViolationException(String message) {
    super(message);
  }

  @Override
  public String code() {
    return "PASSWORD_POLICY_VIOLATION";
  }

  @Override
  public HttpStatus httpStatus() {
    return HttpStatus.UNPROCESSABLE_ENTITY;
  }
}
