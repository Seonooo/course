package com.example.course.common.idempotency;

import java.time.Duration;

public final class IdempotencyPolicy {

  public static final int KEY_MAX_LENGTH = 300;
  public static final int RESPONSE_BODY_MAX_BYTES = 8 * 1024;
  public static final Duration PROCESSING_TIMEOUT = Duration.ofSeconds(30);
  public static final Duration TTL = Duration.ofDays(1);

  private IdempotencyPolicy() {}
}
