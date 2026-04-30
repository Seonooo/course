package com.example.course.common.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.MethodParameter;
import org.springframework.web.context.request.NativeWebRequest;

import com.example.course.common.exception.UnauthorizedException;
import com.example.course.user.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
class LoginUserArgumentResolverTest {

  @Mock private UserRepository userRepository;
  @Mock private MethodParameter parameter;
  @Mock private NativeWebRequest webRequest;

  @InjectMocks private LoginUserArgumentResolver resolver;

  @Test
  @DisplayName("[SC-COURSE-03] X-User-Id 헤더 누락 → UnauthorizedException")
  void 헤더_누락() {
    when(webRequest.getHeader("X-User-Id")).thenReturn(null);

    assertThatThrownBy(() -> resolver.resolveArgument(parameter, null, webRequest, null))
        .isInstanceOf(UnauthorizedException.class)
        .hasMessageContaining("X-User-Id");
  }

  @Test
  @DisplayName("X-User-Id 헤더 빈 문자열 → UnauthorizedException")
  void 헤더_빈문자열() {
    when(webRequest.getHeader("X-User-Id")).thenReturn("   ");

    assertThatThrownBy(() -> resolver.resolveArgument(parameter, null, webRequest, null))
        .isInstanceOf(UnauthorizedException.class);
  }

  @Test
  @DisplayName("X-User-Id 정수 아님 → UnauthorizedException")
  void 정수_아님() {
    when(webRequest.getHeader("X-User-Id")).thenReturn("abc");

    assertThatThrownBy(() -> resolver.resolveArgument(parameter, null, webRequest, null))
        .isInstanceOf(UnauthorizedException.class)
        .hasMessageContaining("올바르지");
  }

  @Test
  @DisplayName("회원이 존재하지 않는 ID → UnauthorizedException")
  void 회원_미존재() {
    when(webRequest.getHeader("X-User-Id")).thenReturn("999");
    when(userRepository.existsById(999L)).thenReturn(false);

    assertThatThrownBy(() -> resolver.resolveArgument(parameter, null, webRequest, null))
        .isInstanceOf(UnauthorizedException.class);
  }

  @Test
  @DisplayName("정상 헤더 + 존재하는 회원 → userId 반환")
  void 정상_반환() throws Exception {
    when(webRequest.getHeader("X-User-Id")).thenReturn("1");
    when(userRepository.existsById(1L)).thenReturn(true);

    Object result = resolver.resolveArgument(parameter, null, webRequest, null);

    assertThat(result).isEqualTo(1L);
  }

  @Test
  @DisplayName("supportsParameter — @LoginUser + Long 파라미터만 지원")
  void supports_LoginUser_Long_only() {
    // 단순 검증: 메서드 동작만 확인
    lenient().when(parameter.getParameterType()).thenReturn((Class) Long.class);
    lenient().when(parameter.hasParameterAnnotation(LoginUser.class)).thenReturn(true);

    assertThat(resolver.supportsParameter(parameter)).isTrue();
  }
}
