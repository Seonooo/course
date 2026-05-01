package com.example.course.common.exception;

import org.springframework.http.HttpStatus;

public class InvalidPageParameterException extends DomainException {

  public InvalidPageParameterException(String message) {
    super(message);
  }

  @Override
  public String code() {
    return "INVALID_PAGE_PARAMETER";
  }

  @Override
  public HttpStatus httpStatus() {
    return HttpStatus.BAD_REQUEST;
  }
}
