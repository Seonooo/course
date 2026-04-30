package com.example.course.common.exception;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

  @ExceptionHandler(DomainException.class)
  public ResponseEntity<ErrorResponse> handleDomainException(DomainException e) {
    return ResponseEntity.status(e.httpStatus()).body(ErrorResponse.of(e.code(), e.getMessage()));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException e) {
    List<Map<String, String>> violations =
        e.getBindingResult().getFieldErrors().stream()
            .map(
                fe ->
                    Map.of(
                        "field",
                        fe.getField(),
                        "reason",
                        fe.getDefaultMessage() == null ? "유효하지 않은 값입니다." : fe.getDefaultMessage()))
            .toList();
    Map<String, Object> details = Map.of("violations", violations);
    return ResponseEntity.badRequest()
        .body(ErrorResponse.of("INVALID_REQUEST", "입력값 검증에 실패했습니다.", details));
  }
}
