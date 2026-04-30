package com.example.course.user;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.example.course.common.exception.PasswordPolicyViolationException;
import com.example.course.user.domain.PasswordPolicy;

class PasswordPolicyTest {

  @DisplayName("[SC-USER-03] 비밀번호 길이 정책 위반 (6자 미만, 10자 초과, 빈 문자열)")
  @ParameterizedTest(name = "\"{0}\"")
  @ValueSource(strings = {"Ab1", "Abc12", "Abcd12345AB", ""})
  void password_길이_정책_위반(String password) {
    assertThatThrownBy(() -> PasswordPolicy.validate(password))
        .isInstanceOf(PasswordPolicyViolationException.class);
  }

  @DisplayName("[SC-USER-03] 1종만 사용 시 거부 (영소만/영대만/숫자만)")
  @ParameterizedTest(name = "\"{0}\"")
  @ValueSource(strings = {"abcdef", "ABCDEF", "123456"})
  void password_1종만_사용_시_거부(String password) {
    assertThatThrownBy(() -> PasswordPolicy.validate(password))
        .isInstanceOf(PasswordPolicyViolationException.class);
  }

  @DisplayName("[SC-USER-07] 2종 이상 조합 시 통과")
  @ParameterizedTest(name = "\"{0}\"")
  @ValueSource(strings = {"abcD12", "abcdEF", "abc123", "ABC123"})
  void password_2종_이상_통과(String password) {
    assertThatCode(() -> PasswordPolicy.validate(password)).doesNotThrowAnyException();
  }

  @Test
  @DisplayName("[SC-USER-03] null 비밀번호 거부")
  void password_null_거부() {
    assertThatThrownBy(() -> PasswordPolicy.validate(null))
        .isInstanceOf(PasswordPolicyViolationException.class);
  }
}
