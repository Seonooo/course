package com.example.course.common.exception;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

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

  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
    String name = e.getName();
    if (isPagingParam(name)) {
      return ResponseEntity.badRequest()
          .body(
              ErrorResponse.of(
                  "INVALID_PAGE_PARAMETER", "페이지/정렬 파라미터 형식이 올바르지 않습니다.", Map.of("field", name)));
    }
    return ResponseEntity.badRequest()
        .body(ErrorResponse.of("INVALID_REQUEST", "요청 파라미터 형식이 올바르지 않습니다.", Map.of("field", name)));
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ErrorResponse> handleUnknown(Exception e) {
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
        .body(ErrorResponse.of("INTERNAL_ERROR", "서버 내부 오류가 발생했습니다."));
  }

  private static boolean isPagingParam(String name) {
    return "page".equals(name) || "size".equals(name) || "sort".equals(name);
  }
}
