package com.example.course.common.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;

class GlobalExceptionHandlerTest {

  private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

  @Test
  @DisplayName("DomainException → 자체 httpStatus + code 매핑")
  void domainException_매핑() {
    ResponseEntity<ErrorResponse> resp =
        handler.handleDomainException(new DuplicateEmailException());

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(resp.getBody()).isNotNull();
    assertThat(resp.getBody().code()).isEqualTo("DUPLICATE_EMAIL");
  }

  @Test
  @DisplayName("UnauthorizedException → 401 UNAUTHORIZED")
  void unauthorizedException_401() {
    ResponseEntity<ErrorResponse> resp =
        handler.handleDomainException(new UnauthorizedException("test"));

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(resp.getBody()).isNotNull();
    assertThat(resp.getBody().code()).isEqualTo("UNAUTHORIZED");
  }

  @Test
  @DisplayName("ForbiddenException → 403 FORBIDDEN")
  void forbiddenException_403() {
    ResponseEntity<ErrorResponse> resp =
        handler.handleDomainException(new ForbiddenException("test"));

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(resp.getBody()).isNotNull();
    assertThat(resp.getBody().code()).isEqualTo("FORBIDDEN");
  }

  @Test
  @DisplayName("InvalidPageParameterException → 400 INVALID_PAGE_PARAMETER")
  void invalidPageParameterException_400() {
    ResponseEntity<ErrorResponse> resp =
        handler.handleDomainException(new InvalidPageParameterException("test"));

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(resp.getBody()).isNotNull();
    assertThat(resp.getBody().code()).isEqualTo("INVALID_PAGE_PARAMETER");
  }

  @Test
  @DisplayName("Fallback Exception → 500 INTERNAL_ERROR")
  void fallbackException_500() {
    ResponseEntity<ErrorResponse> resp = handler.handleUnknown(new RuntimeException("boom"));

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    assertThat(resp.getBody()).isNotNull();
    assertThat(resp.getBody().code()).isEqualTo("INTERNAL_ERROR");
  }

  @Test
  @DisplayName("HttpMessageNotReadableException(JSON 파싱 실패) → 400 INVALID_REQUEST")
  void notReadable_400() {
    ResponseEntity<ErrorResponse> resp =
        handler.handleNotReadable(new HttpMessageNotReadableException("invalid"));

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(resp.getBody()).isNotNull();
    assertThat(resp.getBody().code()).isEqualTo("INVALID_REQUEST");
  }
}
