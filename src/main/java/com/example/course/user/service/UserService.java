package com.example.course.user.service;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.course.common.exception.DuplicateEmailException;
import com.example.course.user.domain.PasswordPolicy;
import com.example.course.user.domain.User;
import com.example.course.user.dto.SignUpRequest;
import com.example.course.user.dto.UserResponse;
import com.example.course.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class UserService {

  private final UserRepository userRepository;
  private final PasswordEncoder passwordEncoder;

  @Transactional
  public UserResponse signUp(SignUpRequest request) {
    PasswordPolicy.validate(request.password());

    if (userRepository.existsByEmail(request.email())) {
      throw new DuplicateEmailException();
    }

    String hash = passwordEncoder.encode(request.password());
    User user =
        User.create(request.name(), request.email(), request.phone(), hash, request.userType());

    try {
      User saved = userRepository.saveAndFlush(user);
      return UserResponse.from(saved);
    } catch (DataIntegrityViolationException e) {
      throw new DuplicateEmailException();
    }
  }
}
