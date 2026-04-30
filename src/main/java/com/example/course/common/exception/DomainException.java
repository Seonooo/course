package com.example.course.common.exception;

import org.springframework.http.HttpStatus;

public abstract class DomainException extends RuntimeException {

  protected DomainException(String message) {
    super(message);
  }

  public abstract String code();

  public abstract HttpStatus httpStatus();
}
