package com.example.course.common.auth;

import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import com.example.course.common.exception.UnauthorizedException;
import com.example.course.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class LoginUserArgumentResolver implements HandlerMethodArgumentResolver {

  private static final String USER_ID_HEADER = "X-User-Id";

  private final UserRepository userRepository;

  @Override
  public boolean supportsParameter(MethodParameter parameter) {
    return parameter.hasParameterAnnotation(LoginUser.class)
        && parameter.getParameterType().equals(Long.class);
  }

  @Override
  public Object resolveArgument(
      MethodParameter parameter,
      ModelAndViewContainer mavContainer,
      NativeWebRequest webRequest,
      WebDataBinderFactory binderFactory) {
    String value = webRequest.getHeader(USER_ID_HEADER);
    if (value == null || value.isBlank()) {
      throw new UnauthorizedException("X-User-Id 헤더가 필요합니다.");
    }
    Long userId;
    try {
      userId = Long.parseLong(value.trim());
    } catch (NumberFormatException e) {
      throw new UnauthorizedException("X-User-Id 헤더 값이 올바르지 않습니다.");
    }
    if (!userRepository.existsById(userId)) {
      throw new UnauthorizedException("회원 정보를 확인할 수 없습니다.");
    }
    return userId;
  }
}
