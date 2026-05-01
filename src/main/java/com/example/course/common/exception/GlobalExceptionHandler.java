package com.example.course.common.exception;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class GlobalExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  @ExceptionHandler(DomainException.class)
  public ResponseEntity<ErrorResponse> handleDomainException(DomainException e) {
    return ResponseEntity.status(e.httpStatus()).body(ErrorResponse.from(e));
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
      Class<?> requiredType = e.getRequiredType();
      // enum 파라미터(현재는 sort) → "지원하지 않는 옵션" + allowed 목록 제공으로 클라이언트 디버깅 지원
      if (requiredType != null && requiredType.isEnum()) {
        List<String> allowed =
            Arrays.stream(requiredType.getEnumConstants())
                .map(c -> ((Enum<?>) c).name().toLowerCase())
                .toList();
        return ResponseEntity.badRequest()
            .body(
                ErrorResponse.of(
                    "INVALID_PAGE_PARAMETER",
                    "지원하지 않는 정렬 옵션입니다.",
                    Map.of("field", name, "allowed", allowed)));
      }
      return ResponseEntity.badRequest()
          .body(
              ErrorResponse.of(
                  "INVALID_PAGE_PARAMETER", "페이지/정렬 파라미터 형식이 올바르지 않습니다.", Map.of("field", name)));
    }
    return ResponseEntity.badRequest()
        .body(ErrorResponse.of("INVALID_REQUEST", "요청 파라미터 형식이 올바르지 않습니다.", Map.of("field", name)));
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<ErrorResponse> handleNotReadable(HttpMessageNotReadableException e) {
    // JSON 파싱 실패 (잘못된 본문, 인코딩 오류, 알 수 없는 enum 값 등) → 400.
    // 빈 본문은 EMPTY_BODY, 그 외는 MALFORMED_BODY로 details.reason 분기.
    boolean empty = isEmptyBody(e);
    String reason = empty ? "EMPTY_BODY" : "MALFORMED_BODY";
    String message = empty ? "요청 본문이 비어있습니다." : "요청 본문을 파싱할 수 없습니다.";
    return ResponseEntity.badRequest()
        .body(ErrorResponse.of("INVALID_REQUEST", message, Map.of("reason", reason)));
  }

  @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
  public ResponseEntity<ErrorResponse> handleUnsupportedMediaType(
      HttpMediaTypeNotSupportedException e) {
    // Content-Type 누락/미지원 → 415.
    Map<String, Object> details =
        Map.of("reason", "UNSUPPORTED_MEDIA_TYPE", "supported", List.of("application/json"));
    return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
        .body(ErrorResponse.of("INVALID_REQUEST", "지원하지 않는 Content-Type입니다.", details));
  }

  private static boolean isEmptyBody(HttpMessageNotReadableException e) {
    String msg = e.getMessage();
    return msg != null
        && (msg.contains("Required request body is missing") || msg.contains("No content to map"));
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ErrorResponse> handleUnknown(Exception e) {
    // fallback handler — silent fail 방지 위해 반드시 stack trace 로깅
    log.error("Unhandled exception in request processing", e);
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
        .body(ErrorResponse.of("INTERNAL_ERROR", "서버 내부 오류가 발생했습니다."));
  }

  private static boolean isPagingParam(String name) {
    return "page".equals(name) || "size".equals(name) || "sort".equals(name);
  }
}
