package com.example.course.common.idempotency;

import java.time.Instant;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class IdempotencyCleanupJob {

  private final IdempotencyKeyRepository repository;

  @Scheduled(cron = "0 0 0 * * *")
  @Transactional
  public void cleanupExpired() {
    cleanup(Instant.now());
  }

  @Transactional
  public int cleanup(Instant now) {
    return repository.deleteExpired(now.minus(IdempotencyPolicy.TTL));
  }
}
