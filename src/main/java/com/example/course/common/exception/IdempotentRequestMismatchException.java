package com.example.course.common.exception;

import org.springframework.http.HttpStatus;

public class IdempotentRequestMismatchException extends DomainException {

  public IdempotentRequestMismatchException() {
    super("동일 멱등키로 다른 본문 요청이 도착했습니다.");
  }

  @Override
  public String code() {
    return "IDEMPOTENT_REQUEST_MISMATCH";
  }

  @Override
  public HttpStatus httpStatus() {
    return HttpStatus.UNPROCESSABLE_ENTITY;
  }
}
