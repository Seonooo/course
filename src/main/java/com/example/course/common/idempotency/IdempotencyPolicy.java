package com.example.course.common.idempotency;

import java.time.Duration;

public final class IdempotencyPolicy {

  public static final int KEY_MAX_LENGTH = 300;
  // 16KB. 정상 50개 응답이 약 6~8KB이므로 약 2배 여유. 정상 동작은 항상 캐시 적용,
  // 미적용은 비정상 응답에 한정. 초과 시 R3(DB 유니크 제약)이 정합성 방어.
  public static final int RESPONSE_BODY_MAX_BYTES = 16 * 1024;
  public static final Duration PROCESSING_TIMEOUT = Duration.ofSeconds(30);
  public static final Duration TTL = Duration.ofDays(1);

  private IdempotencyPolicy() {}
}
