package com.example.course.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;

import com.example.course.user.domain.UserType;
import com.example.course.user.dto.SignUpRequest;
import com.example.course.user.repository.UserRepository;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class UserSignUpConcurrencyTest {

  private static final int THREAD_COUNT = 16;

  @Autowired private TestRestTemplate restTemplate;

  @Autowired private UserRepository userRepository;

  @AfterEach
  void cleanup() {
    userRepository.deleteAll();
  }

  @Test
  @DisplayName("[SC-USER-CONCURRENCY-01] 동일 이메일로 동시 가입 시 정확히 1건만 201, 나머지는 409 DUPLICATE_EMAIL")
  void signUp_동시_가입_시_이메일_유니크() throws Exception {
    String email = "race@example.com";
    ExecutorService executor = Executors.newFixedThreadPool(THREAD_COUNT);
    CountDownLatch ready = new CountDownLatch(THREAD_COUNT);
    CountDownLatch start = new CountDownLatch(1);
    CountDownLatch done = new CountDownLatch(THREAD_COUNT);
    AtomicInteger created = new AtomicInteger();
    AtomicInteger conflict = new AtomicInteger();
    AtomicInteger other = new AtomicInteger();

    for (int i = 0; i < THREAD_COUNT; i++) {
      int idx = i;
      executor.submit(
          () -> {
            try {
              ready.countDown();
              start.await();
              SignUpRequest req =
                  new SignUpRequest(
                      "user" + idx, email, "010-1111-1111", "Pass12", UserType.STUDENT);
              ResponseEntity<String> resp =
                  restTemplate.postForEntity("/api/users", req, String.class);
              HttpStatusCode code = resp.getStatusCode();
              if (code.equals(HttpStatus.CREATED)) {
                created.incrementAndGet();
              } else if (code.equals(HttpStatus.CONFLICT)) {
                conflict.incrementAndGet();
              } else {
                other.incrementAndGet();
              }
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
            } finally {
              done.countDown();
            }
          });
    }
    ready.await();
    start.countDown();
    boolean finished = done.await(30, TimeUnit.SECONDS);
    executor.shutdownNow();

    assertThat(finished).as("모든 요청이 30초 내에 완료").isTrue();
    assertThat(other.get()).as("예상치 못한 응답 코드 없음").isZero();
    assertThat(created.get()).as("정확히 1건만 가입 성공").isEqualTo(1);
    assertThat(conflict.get()).as("나머지는 409 DUPLICATE_EMAIL").isEqualTo(THREAD_COUNT - 1);
    assertThat(userRepository.findByEmail(email)).isPresent();
    assertThat(userRepository.count()).isEqualTo(1);
  }
}
