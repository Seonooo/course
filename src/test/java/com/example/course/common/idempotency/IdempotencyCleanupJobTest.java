package com.example.course.common.idempotency;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class IdempotencyCleanupJobTest {

  @Autowired private IdempotencyCleanupJob job;

  @Autowired private IdempotencyKeyRepository repository;

  @AfterEach
  void cleanup() {
    repository.deleteAll();
  }

  private IdempotencyKeyEntity build(String key, Instant createdAt) {
    return IdempotencyKeyEntity.builder()
        .userId(1L)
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
  @DisplayName("cleanup — 24시간 이전 레코드는 삭제, 이내 레코드는 보존")
  void 만료_레코드_삭제() {
    Instant now = Instant.now();
    repository.save(build("old", now.minus(Duration.ofDays(2))));
    repository.save(build("recent", now.minus(Duration.ofMinutes(10))));

    int deleted = job.cleanup(now);

    assertThat(deleted).isEqualTo(1);
    assertThat(repository.count()).isEqualTo(1);
  }
}
