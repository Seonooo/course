package com.example.course.common.idempotency;

import java.time.Duration;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(
    name = "idempotency_keys",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uk_idem_user_key_url_method",
            columnNames = {"user_id", "idempotency_key", "request_url", "http_method"}),
    indexes = @Index(name = "idx_idem_created_at", columnList = "created_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IdempotencyKeyEntity {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "user_id", nullable = false)
  private Long userId;

  @Column(name = "idempotency_key", nullable = false, length = 300)
  private String idempotencyKey;

  @Column(name = "request_url", nullable = false, length = 255)
  private String requestUrl;

  @Column(name = "http_method", nullable = false, length = 10)
  private String httpMethod;

  @Column(name = "request_hash", nullable = false, length = 64)
  private String requestHash;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private IdempotencyStatus status;

  @Column(name = "response_status")
  private Integer responseStatus;

  @Column(name = "response_body", length = 16384)
  private String responseBody;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "completed_at")
  private Instant completedAt;

  @Builder
  private IdempotencyKeyEntity(
      Long userId,
      String idempotencyKey,
      String requestUrl,
      String httpMethod,
      String requestHash,
      IdempotencyStatus status,
      Integer responseStatus,
      String responseBody,
      Instant createdAt,
      Instant completedAt) {
    this.userId = userId;
    this.idempotencyKey = idempotencyKey;
    this.requestUrl = requestUrl;
    this.httpMethod = httpMethod;
    this.requestHash = requestHash;
    this.status = status;
    this.responseStatus = responseStatus;
    this.responseBody = responseBody;
    this.createdAt = createdAt;
    this.completedAt = completedAt;
  }

  public static IdempotencyKeyEntity startProcessing(
      Long userId, String key, String url, String method, String hash, Instant now) {
    return IdempotencyKeyEntity.builder()
        .userId(userId)
        .idempotencyKey(key)
        .requestUrl(url)
        .httpMethod(method)
        .requestHash(hash)
        .status(IdempotencyStatus.IN_PROGRESS)
        .createdAt(now)
        .build();
  }

  public void markCompleted(int httpStatus, String body, Instant now) {
    this.status = IdempotencyStatus.COMPLETED;
    this.responseStatus = httpStatus;
    this.responseBody = body;
    this.completedAt = now;
  }

  public boolean isStale(Instant now, Duration timeout) {
    return createdAt.plus(timeout).isBefore(now);
  }

  public void refreshAsInProgress(String newHash, Instant now) {
    this.requestHash = newHash;
    this.status = IdempotencyStatus.IN_PROGRESS;
    this.responseStatus = null;
    this.responseBody = null;
    this.completedAt = null;
    this.createdAt = now;
  }
}
