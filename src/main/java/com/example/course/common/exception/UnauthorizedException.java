package com.example.course.common.exception;

import org.springframework.http.HttpStatus;

public class UnauthorizedException extends DomainException {

  public UnauthorizedException(String message) {
    super(message);
  }

  @Override
  public String code() {
    return "UNAUTHORIZED";
  }

  @Override
  public HttpStatus httpStatus() {
    return HttpStatus.UNAUTHORIZED;
  }
}
