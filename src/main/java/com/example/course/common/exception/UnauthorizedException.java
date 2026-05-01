package com.example.course.common.exception;

import java.util.Map;

import org.springframework.http.HttpStatus;

public class UnauthorizedException extends DomainException {

  public enum Reason {
    MISSING,
    INVALID_FORMAT,
    USER_NOT_FOUND
  }

  private final Reason reason;

  public UnauthorizedException(Reason reason) {
    super("인증에 실패했습니다.");
    this.reason = reason;
  }

  public UnauthorizedException(Reason reason, String message) {
    super(message);
    this.reason = reason;
  }

  /** 메시지만 받는 기존 시그니처 호환 — reason은 USER_NOT_FOUND 기본 (도메인 검증 실패에 자주 사용). */
  public UnauthorizedException(String message) {
    super(message);
    this.reason = Reason.USER_NOT_FOUND;
  }

  public Reason getReason() {
    return reason;
  }

  @Override
  public String code() {
    return "UNAUTHORIZED";
  }

  @Override
  public HttpStatus httpStatus() {
    return HttpStatus.UNAUTHORIZED;
  }

  @Override
  public Map<String, Object> getDetails() {
    return Map.of("reason", reason.name());
  }
}
