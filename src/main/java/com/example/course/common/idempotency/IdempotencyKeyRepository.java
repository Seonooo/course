package com.example.course.common.idempotency;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IdempotencyKeyRepository extends JpaRepository<IdempotencyKeyEntity, Long> {

  Optional<IdempotencyKeyEntity> findByUserIdAndIdempotencyKeyAndRequestUrlAndHttpMethod(
      Long userId, String idempotencyKey, String requestUrl, String httpMethod);

  @Modifying
  @Query("DELETE FROM IdempotencyKeyEntity i WHERE i.createdAt < :before")
  int deleteExpired(@Param("before") Instant before);
}
