package com.example.course.user;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.example.course.user.domain.UserType;
import com.example.course.user.dto.SignUpRequest;
import com.example.course.user.dto.UserResponse;
import com.example.course.user.repository.UserRepository;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class UserSignUpIntegrationTest {

  @Autowired private TestRestTemplate restTemplate;

  @Autowired private UserRepository userRepository;

  @AfterEach
  void cleanup() {
    userRepository.deleteAll();
  }

  @Test
  @DisplayName("[SC-USER-01] 수강생 정상 가입 — DB 영속화 + 201 + 응답 필드 검증")
  void signUp_수강생_정상_가입() {
    SignUpRequest req =
        new SignUpRequest("홍길동", "hong@example.com", "010-1234-5678", "Pass12", UserType.STUDENT);

    ResponseEntity<UserResponse> resp =
        restTemplate.postForEntity("/api/users", req, UserResponse.class);

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    UserResponse body = resp.getBody();
    assertThat(body).isNotNull();
    assertThat(body.id()).isPositive();
    assertThat(body.name()).isEqualTo("홍길동");
    assertThat(body.email()).isEqualTo("hong@example.com");
    assertThat(body.userType()).isEqualTo(UserType.STUDENT);
    assertThat(body.createdAt()).isNotNull();
  }

  @Test
  @DisplayName("[SC-USER-05] 강사 정상 가입")
  void signUp_강사로_정상_가입() {
    SignUpRequest req =
        new SignUpRequest(
            "김강사", "inst@example.com", "010-1111-2222", "Pass12", UserType.INSTRUCTOR);

    ResponseEntity<UserResponse> resp =
        restTemplate.postForEntity("/api/users", req, UserResponse.class);

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(resp.getBody()).isNotNull();
    assertThat(resp.getBody().userType()).isEqualTo(UserType.INSTRUCTOR);
  }

  @Test
  @DisplayName("[SC-USER-04] 이메일 중복 시 409 DUPLICATE_EMAIL")
  void signUp_이메일_중복시_409() {
    SignUpRequest first =
        new SignUpRequest("A", "dup@example.com", "010-1111-1111", "Pass12", UserType.STUDENT);
    restTemplate.postForEntity("/api/users", first, UserResponse.class);

    SignUpRequest second =
        new SignUpRequest("B", "dup@example.com", "010-2222-2222", "Pass12", UserType.STUDENT);
    ResponseEntity<String> resp = restTemplate.postForEntity("/api/users", second, String.class);

    assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(resp.getBody()).contains("DUPLICATE_EMAIL");
    assertThat(userRepository.count()).isEqualTo(1);
  }

  @Test
  @DisplayName("[SC-USER-04-CASE] 이메일 정규화 후 동일 이메일 인식 (trim + lowercase) → 409")
  void signUp_이메일_정규화_후_중복_409() {
    SignUpRequest a =
        new SignUpRequest("A", "user@example.com", "010-1111-1111", "Pass12", UserType.STUDENT);
    SignUpRequest b =
        new SignUpRequest("B", "  User@Example.com  ", "010-2222-2222", "Pass12", UserType.STUDENT);

    ResponseEntity<UserResponse> r1 =
        restTemplate.postForEntity("/api/users", a, UserResponse.class);
    ResponseEntity<String> r2 = restTemplate.postForEntity("/api/users", b, String.class);

    assertThat(r1.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(r2.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(r2.getBody()).contains("DUPLICATE_EMAIL");
    assertThat(userRepository.count()).isEqualTo(1);
  }
}
