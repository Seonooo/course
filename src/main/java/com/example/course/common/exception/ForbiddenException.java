package com.example.course.common.exception;

import org.springframework.http.HttpStatus;

public class ForbiddenException extends DomainException {

  public ForbiddenException(String message) {
    super(message);
  }

  @Override
  public String code() {
    return "FORBIDDEN";
  }

  @Override
  public HttpStatus httpStatus() {
    return HttpStatus.FORBIDDEN;
  }
}
