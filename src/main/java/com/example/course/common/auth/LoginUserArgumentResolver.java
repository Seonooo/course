package com.example.course.common.auth;

import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import com.example.course.common.exception.UnauthorizedException;
import com.example.course.common.exception.UnauthorizedException.Reason;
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
    if (value == null) {
      throw new UnauthorizedException(Reason.MISSING);
    }
    if (value.isBlank()) {
      throw new UnauthorizedException(Reason.INVALID_FORMAT);
    }
    Long userId;
    try {
      userId = Long.parseLong(value.trim());
    } catch (NumberFormatException e) {
      throw new UnauthorizedException(Reason.INVALID_FORMAT);
    }
    if (userId <= 0) {
      throw new UnauthorizedException(Reason.INVALID_FORMAT);
    }
    if (!userRepository.existsById(userId)) {
      throw new UnauthorizedException(Reason.USER_NOT_FOUND);
    }
    return userId;
  }
}
