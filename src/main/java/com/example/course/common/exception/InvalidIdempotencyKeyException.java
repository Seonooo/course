package com.example.course.common.exception;

import org.springframework.http.HttpStatus;

public class InvalidIdempotencyKeyException extends DomainException {

  public InvalidIdempotencyKeyException() {
    super("Idempotency-Key 헤더 형식이 올바르지 않습니다.");
  }

  @Override
  public String code() {
    return "INVALID_IDEMPOTENCY_KEY";
  }

  @Override
  public HttpStatus httpStatus() {
    return HttpStatus.BAD_REQUEST;
  }
}
