package com.example.course.common.exception;

import org.springframework.http.HttpStatus;

public class IdempotentRequestProcessingException extends DomainException {

  public IdempotentRequestProcessingException() {
    super("동일 멱등키 요청이 처리 중입니다.");
  }

  @Override
  public String code() {
    return "IDEMPOTENT_REQUEST_PROCESSING";
  }

  @Override
  public HttpStatus httpStatus() {
    return HttpStatus.CONFLICT;
  }
}
