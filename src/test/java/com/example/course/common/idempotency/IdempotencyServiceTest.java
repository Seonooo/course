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
class IdempotencyServiceTest {

  private static final Long USER_ID = 1L;
  private static final String KEY = "abc-123";
  private static final String URL = "/api/enrollments";
  private static final String METHOD = "POST";
  private static final String HASH = "hash-aaa";

  @Autowired private IdempotencyService service;

  @Autowired private IdempotencyKeyRepository repository;

  @AfterEach
  void cleanup() {
    repository.deleteAll();
  }

  @Test
  @DisplayName("precheck — 신규 키 → Proceed + IN_PROGRESS 레코드 INSERT")
  void precheck_신규_Proceed() {
    IdempotencyPrecheck pre = service.precheck(USER_ID, KEY, URL, METHOD, HASH);

    assertThat(pre).isInstanceOf(IdempotencyPrecheck.Proceed.class);
    assertThat(repository.count()).isEqualTo(1);
  }

  @Test
  @DisplayName("precheck — COMPLETED + 동일 hash → Cached")
  void precheck_completed_동일hash_Cached() {
    service.precheck(USER_ID, KEY, URL, METHOD, HASH);
    service.complete(USER_ID, KEY, URL, METHOD, 200, "{\"ok\":true}");

    IdempotencyPrecheck pre = service.precheck(USER_ID, KEY, URL, METHOD, HASH);

    assertThat(pre).isInstanceOf(IdempotencyPrecheck.Cached.class);
    IdempotencyPrecheck.Cached cached = (IdempotencyPrecheck.Cached) pre;
    assertThat(cached.httpStatus()).isEqualTo(200);
    assertThat(cached.body()).isEqualTo("{\"ok\":true}");
  }

  @Test
  @DisplayName("precheck — COMPLETED + 다른 hash → Mismatch")
  void precheck_completed_다른hash_Mismatch() {
    service.precheck(USER_ID, KEY, URL, METHOD, HASH);
    service.complete(USER_ID, KEY, URL, METHOD, 200, "{}");

    IdempotencyPrecheck pre = service.precheck(USER_ID, KEY, URL, METHOD, "different-hash");

    assertThat(pre).isInstanceOf(IdempotencyPrecheck.Mismatch.class);
  }

  @Test
  @DisplayName("precheck — IN_PROGRESS 30초 이내 → Processing")
  void precheck_in_progress_30초_이내_Processing() {
    service.precheck(USER_ID, KEY, URL, METHOD, HASH);

    IdempotencyPrecheck pre = service.precheck(USER_ID, KEY, URL, METHOD, HASH);

    assertThat(pre).isInstanceOf(IdempotencyPrecheck.Processing.class);
  }

  @Test
  @DisplayName("precheck — COMPLETED + TTL(1일) 초과 → lazy 검증 → 새 IN_PROGRESS, Proceed")
  void precheck_completed_TTL_초과_lazy_Proceed() {
    IdempotencyKeyEntity expired =
        IdempotencyKeyEntity.builder()
            .userId(USER_ID)
            .idempotencyKey(KEY)
            .requestUrl(URL)
            .httpMethod(METHOD)
            .requestHash(HASH)
            .status(IdempotencyStatus.COMPLETED)
            .responseStatus(200)
            .responseBody("{\"old\":true}")
            .createdAt(Instant.now().minus(Duration.ofDays(2)))
            .completedAt(Instant.now().minus(Duration.ofDays(2)))
            .build();
    repository.saveAndFlush(expired);

    IdempotencyPrecheck pre = service.precheck(USER_ID, KEY, URL, METHOD, HASH);

    assertThat(pre).isInstanceOf(IdempotencyPrecheck.Proceed.class);
    IdempotencyKeyEntity reloaded = repository.findAll().get(0);
    assertThat(reloaded.getStatus()).isEqualTo(IdempotencyStatus.IN_PROGRESS);
    assertThat(reloaded.getResponseBody()).isNull();
  }

  @Test
  @DisplayName("precheck — IN_PROGRESS 30초 초과 → stale 처리, Proceed 반환")
  void precheck_stale_Proceed() {
    IdempotencyKeyEntity stale =
        IdempotencyKeyEntity.builder()
            .userId(USER_ID)
            .idempotencyKey(KEY)
            .requestUrl(URL)
            .httpMethod(METHOD)
            .requestHash(HASH)
            .status(IdempotencyStatus.IN_PROGRESS)
            .createdAt(Instant.now().minus(Duration.ofSeconds(60)))
            .build();
    repository.saveAndFlush(stale);

    IdempotencyPrecheck pre = service.precheck(USER_ID, KEY, URL, METHOD, "new-hash");

    assertThat(pre).isInstanceOf(IdempotencyPrecheck.Proceed.class);
    IdempotencyKeyEntity reloaded = repository.findAll().get(0);
    assertThat(reloaded.getStatus()).isEqualTo(IdempotencyStatus.IN_PROGRESS);
    assertThat(reloaded.getRequestHash()).isEqualTo("new-hash");
  }

  @Test
  @DisplayName("complete — 정상 응답 저장 (status=COMPLETED, responseStatus/Body)")
  void complete_정상_저장() {
    service.precheck(USER_ID, KEY, URL, METHOD, HASH);

    service.complete(USER_ID, KEY, URL, METHOD, 200, "{\"ok\":true}");

    IdempotencyKeyEntity stored = repository.findAll().get(0);
    assertThat(stored.getStatus()).isEqualTo(IdempotencyStatus.COMPLETED);
    assertThat(stored.getResponseStatus()).isEqualTo(200);
    assertThat(stored.getResponseBody()).isEqualTo("{\"ok\":true}");
    assertThat(stored.getCompletedAt()).isNotNull();
  }

  @Test
  @DisplayName("complete — 16KB 초과 응답 → 미캐시 (레코드 삭제)")
  void complete_16KB_초과_미캐시() {
    service.precheck(USER_ID, KEY, URL, METHOD, HASH);
    String bigBody = "x".repeat(IdempotencyPolicy.RESPONSE_BODY_MAX_BYTES + 1);

    service.complete(USER_ID, KEY, URL, METHOD, 200, bigBody);

    assertThat(repository.count()).isZero();
  }

  @Test
  @DisplayName("complete — 16KB 정확히는 캐시 적용")
  void complete_16KB_경계_캐시_적용() {
    service.precheck(USER_ID, KEY, URL, METHOD, HASH);
    String bodyAtLimit = "x".repeat(IdempotencyPolicy.RESPONSE_BODY_MAX_BYTES);

    service.complete(USER_ID, KEY, URL, METHOD, 200, bodyAtLimit);

    IdempotencyKeyEntity stored = repository.findAll().get(0);
    assertThat(stored.getStatus()).isEqualTo(IdempotencyStatus.COMPLETED);
    assertThat(stored.getResponseBody()).hasSize(IdempotencyPolicy.RESPONSE_BODY_MAX_BYTES);
  }

  @Test
  @DisplayName("discard — IN_PROGRESS 레코드 삭제")
  void discard_삭제() {
    service.precheck(USER_ID, KEY, URL, METHOD, HASH);

    service.discard(USER_ID, KEY, URL, METHOD);

    assertThat(repository.count()).isZero();
  }
}
