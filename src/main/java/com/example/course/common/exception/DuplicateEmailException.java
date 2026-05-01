package com.example.course.common.exception;

import org.springframework.http.HttpStatus;

public class DuplicateEmailException extends DomainException {

  public DuplicateEmailException() {
    super("이미 등록된 이메일입니다.");
  }

  @Override
  public String code() {
    return "DUPLICATE_EMAIL";
  }

  @Override
  public HttpStatus httpStatus() {
    return HttpStatus.CONFLICT;
  }
}
