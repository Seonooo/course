package com.example.course.common.exception;

import java.util.Map;

import org.springframework.http.HttpStatus;

public abstract class DomainException extends RuntimeException {

  protected DomainException(String message) {
    super(message);
  }

  public abstract String code();

  public abstract HttpStatus httpStatus();

  /** 응답 details 필드. 기본은 null — 서브클래스가 필요 시 오버라이드. */
  public Map<String, Object> getDetails() {
    return null;
  }
}
