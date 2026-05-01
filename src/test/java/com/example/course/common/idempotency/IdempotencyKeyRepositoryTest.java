package com.example.course.common.idempotency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;

@DataJpaTest
class IdempotencyKeyRepositoryTest {

  @Autowired private TestEntityManager em;

  @Autowired private IdempotencyKeyRepository repository;

  private IdempotencyKeyEntity build(Long userId, String key, Instant createdAt) {
    return IdempotencyKeyEntity.builder()
        .userId(userId)
        .idempotencyKey(key)
        .requestUrl("/api/enrollments")
        .httpMethod("POST")
        .requestHash("h")
        .status(IdempotencyStatus.COMPLETED)
        .responseStatus(200)
        .responseBody("{}")
        .createdAt(createdAt)
        .completedAt(createdAt)
        .build();
  }

  @Test
  @DisplayName("(userId, key, url, method) UNIQUE 제약 — 동일 4-tuple 중복 시 DataIntegrityViolation")
  void unique_제약_동작() {
    repository.saveAndFlush(build(1L, "k1", Instant.now()));

    assertThatThrownBy(() -> repository.saveAndFlush(build(1L, "k1", Instant.now())))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  @DisplayName("deleteExpired — 기준 시각 이전 레코드 삭제, 이후 레코드 보존")
  void deleteExpired_동작() {
    Instant now = Instant.now();
    em.persist(build(1L, "old1", now.minus(Duration.ofDays(2))));
    em.persist(build(1L, "old2", now.minus(Duration.ofHours(36))));
    em.persist(build(1L, "recent1", now.minus(Duration.ofMinutes(10))));
    em.flush();

    int deleted = repository.deleteExpired(now.minus(Duration.ofDays(1)));
    em.flush();

    assertThat(deleted).isEqualTo(2);
    assertThat(repository.count()).isEqualTo(1);
  }
}
