package com.example.course.user.domain;

import com.example.course.common.exception.PasswordPolicyViolationException;

public final class PasswordPolicy {

  private static final int MIN_LENGTH = 6;
  private static final int MAX_LENGTH = 10;
  private static final int MIN_CHARACTER_TYPES = 2;

  private PasswordPolicy() {}

  public static void validate(String rawPassword) {
    if (rawPassword == null) {
      throw new PasswordPolicyViolationException("비밀번호는 필수입니다.");
    }
    int length = rawPassword.length();
    if (length < MIN_LENGTH || length > MAX_LENGTH) {
      throw new PasswordPolicyViolationException(
          "비밀번호는 " + MIN_LENGTH + "자 이상 " + MAX_LENGTH + "자 이하여야 합니다.");
    }
    int types = 0;
    if (containsLower(rawPassword)) types++;
    if (containsUpper(rawPassword)) types++;
    if (containsDigit(rawPassword)) types++;
    if (types < MIN_CHARACTER_TYPES) {
      throw new PasswordPolicyViolationException("비밀번호는 영문 대/소문자, 숫자 중 2종 이상을 포함해야 합니다.");
    }
  }

  private static boolean containsLower(String s) {
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c >= 'a' && c <= 'z') return true;
    }
    return false;
  }

  private static boolean containsUpper(String s) {
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c >= 'A' && c <= 'Z') return true;
    }
    return false;
  }

  private static boolean containsDigit(String s) {
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c >= '0' && c <= '9') return true;
    }
    return false;
  }
}
