package com.example.course.enrollment.controller;

import java.nio.charset.StandardCharsets;

import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.course.common.auth.LoginUser;
import com.example.course.common.exception.DomainException;
import com.example.course.common.exception.ErrorResponse;
import com.example.course.common.exception.IdempotentRequestMismatchException;
import com.example.course.common.exception.IdempotentRequestProcessingException;
import com.example.course.common.exception.InvalidIdempotencyKeyException;
import com.example.course.common.idempotency.IdempotencyPolicy;
import com.example.course.common.idempotency.IdempotencyPrecheck;
import com.example.course.common.idempotency.IdempotencyService;
import com.example.course.common.idempotency.RequestHashUtil;
import com.example.course.enrollment.dto.EnrollmentRequest;
import com.example.course.enrollment.dto.MultiEnrollmentResponse;
import com.example.course.enrollment.service.EnrollmentService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(
    name = "Enrollment",
    description = "다수 강의 선착순 수강 신청. 동시성·멱등성 정책: docs/concurrency.md. 상세 명세: docs/api-spec.md §4.4")
@RestController
@RequestMapping("/api/enrollments")
@RequiredArgsConstructor
public class EnrollmentController {

  private static final String API_URL = "/api/enrollments";
  private static final String API_METHOD = "POST";

  private final EnrollmentService enrollmentService;
  private final IdempotencyService idempotencyService;
  private final ObjectMapper objectMapper;

  @Operation(summary = "수강 신청 (다수 강의)")
  @PostMapping
  public ResponseEntity<?> enroll(
      @LoginUser Long userId,
      @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
      @Valid @RequestBody EnrollmentRequest request)
      throws JsonProcessingException {

    if (idempotencyKey == null) {
      return ResponseEntity.ok(enrollmentService.enroll(userId, request.courseIds()));
    }

    if (idempotencyKey.isBlank()
        || idempotencyKey.length() > IdempotencyPolicy.KEY_MAX_LENGTH
        || idempotencyKey.contains(" ")) {
      throw new InvalidIdempotencyKeyException();
    }

    String bodyJson = objectMapper.writeValueAsString(request);
    String bodyHash = RequestHashUtil.sha256(bodyJson);

    IdempotencyPrecheck pre =
        idempotencyService.precheck(userId, idempotencyKey, API_URL, API_METHOD, bodyHash);

    return switch (pre) {
      case IdempotencyPrecheck.Cached c -> respondCached(c);
      case IdempotencyPrecheck.Processing p -> throw new IdempotentRequestProcessingException();
      case IdempotencyPrecheck.Mismatch m -> throw new IdempotentRequestMismatchException();
      case IdempotencyPrecheck.Proceed proceed -> processAndCache(userId, idempotencyKey, request);
    };
  }

  private ResponseEntity<byte[]> respondCached(IdempotencyPrecheck.Cached c) {
    return ResponseEntity.status(c.httpStatus())
        .contentType(MediaType.APPLICATION_JSON)
        .body(c.body().getBytes(StandardCharsets.UTF_8));
  }

  private ResponseEntity<?> processAndCache(Long userId, String key, EnrollmentRequest request)
      throws JsonProcessingException {
    try {
      MultiEnrollmentResponse resp = enrollmentService.enroll(userId, request.courseIds());
      String respJson = objectMapper.writeValueAsString(resp);
      idempotencyService.complete(userId, key, API_URL, API_METHOD, 200, respJson);
      return ResponseEntity.ok(resp);
    } catch (DomainException e) {
      // 4xx 도메인 예외 — 응답 캐시 + 글로벌 핸들러로 throw
      String errJson = objectMapper.writeValueAsString(ErrorResponse.from(e));
      idempotencyService.complete(
          userId, key, API_URL, API_METHOD, e.httpStatus().value(), errJson);
      throw e;
    } catch (RuntimeException e) {
      // 5xx 시스템 예외 — IN_PROGRESS 레코드 삭제 후 미캐시 (다음 요청은 재처리)
      idempotencyService.discard(userId, key, API_URL, API_METHOD);
      throw e;
    }
  }
}
