package com.example.course.common.idempotency;

public sealed interface IdempotencyPrecheck
    permits IdempotencyPrecheck.Proceed,
        IdempotencyPrecheck.Cached,
        IdempotencyPrecheck.Processing,
        IdempotencyPrecheck.Mismatch {

  record Proceed() implements IdempotencyPrecheck {}

  record Cached(int httpStatus, String body) implements IdempotencyPrecheck {}

  record Processing() implements IdempotencyPrecheck {}

  record Mismatch() implements IdempotencyPrecheck {}
}
