package com.example.course.user;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.example.course.user.domain.User;
import com.example.course.user.domain.UserType;
import com.example.course.user.dto.SignUpRequest;
import com.example.course.user.repository.UserRepository;
import com.example.course.user.service.UserService;

@SpringBootTest
class PasswordHashingTest {

  @Autowired private UserService userService;

  @Autowired private UserRepository userRepository;

  @Autowired private PasswordEncoder passwordEncoder;

  @AfterEach
  void cleanup() {
    userRepository.deleteAll();
  }

  @Test
  @DisplayName("[SC-USER-06] 비밀번호는 평문이 아닌 BCrypt 해시로 저장되며 matches로 검증 가능")
  void password_평문_저장_금지() {
    String raw = "Pass12";
    userService.signUp(new SignUpRequest("홍길동", "h@x.com", "010-1111-1111", raw, UserType.STUDENT));

    User saved = userRepository.findByEmail("h@x.com").orElseThrow();
    assertThat(saved.getPasswordHash()).isNotEqualTo(raw);
    // BCrypt 해시 형식: $2a$|$2b$|$2y$ 시작, total 60자
    assertThat(saved.getPasswordHash()).matches("^\\$2[aby]\\$\\d{2}\\$.{53}$");
    assertThat(passwordEncoder.matches(raw, saved.getPasswordHash())).isTrue();
    assertThat(passwordEncoder.matches("WrongPwd", saved.getPasswordHash())).isFalse();
  }
}
