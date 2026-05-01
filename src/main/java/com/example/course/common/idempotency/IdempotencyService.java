package com.example.course.common.idempotency;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class IdempotencyService {

  private final IdempotencyKeyRepository repository;

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public IdempotencyPrecheck precheck(
      Long userId, String key, String url, String method, String bodyHash) {
    Instant now = Instant.now();
    Optional<IdempotencyKeyEntity> existing =
        repository.findByUserIdAndIdempotencyKeyAndRequestUrlAndHttpMethod(
            userId, key, url, method);

    if (existing.isEmpty()) {
      repository.save(
          IdempotencyKeyEntity.startProcessing(userId, key, url, method, bodyHash, now));
      return new IdempotencyPrecheck.Proceed();
    }

    IdempotencyKeyEntity record = existing.get();

    if (record.getStatus() == IdempotencyStatus.COMPLETED) {
      // Lazy TTL 검증 — concurrency.md §3.5 (lazy + 배치 이중 전략의 lazy 측)
      if (record.isStale(now, IdempotencyPolicy.TTL)) {
        record.refreshAsInProgress(bodyHash, now);
        return new IdempotencyPrecheck.Proceed();
      }
      if (record.getRequestHash().equals(bodyHash)) {
        return new IdempotencyPrecheck.Cached(record.getResponseStatus(), record.getResponseBody());
      }
      return new IdempotencyPrecheck.Mismatch();
    }

    // IN_PROGRESS — 30초 초과 시 stale 처리
    if (record.isStale(now, IdempotencyPolicy.PROCESSING_TIMEOUT)) {
      record.refreshAsInProgress(bodyHash, now);
      return new IdempotencyPrecheck.Proceed();
    }

    return new IdempotencyPrecheck.Processing();
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void complete(
      Long userId, String key, String url, String method, int httpStatus, String body) {
    Optional<IdempotencyKeyEntity> existing =
        repository.findByUserIdAndIdempotencyKeyAndRequestUrlAndHttpMethod(
            userId, key, url, method);
    if (existing.isEmpty()) {
      return;
    }
    IdempotencyKeyEntity record = existing.get();

    int bytes = body.getBytes(StandardCharsets.UTF_8).length;
    if (bytes > IdempotencyPolicy.RESPONSE_BODY_MAX_BYTES) {
      repository.delete(record);
      return;
    }
    record.markCompleted(httpStatus, body, Instant.now());
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void discard(Long userId, String key, String url, String method) {
    repository
        .findByUserIdAndIdempotencyKeyAndRequestUrlAndHttpMethod(userId, key, url, method)
        .ifPresent(repository::delete);
  }
}
