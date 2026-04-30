package com.example.course.user.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, length = 50)
  private String name;

  @Column(unique = true, nullable = false, length = 255)
  private String email;

  @Column(nullable = false, length = 20)
  private String phone;

  @Column(name = "password_hash", nullable = false, length = 255)
  private String passwordHash;

  @Enumerated(EnumType.STRING)
  @Column(name = "user_type", nullable = false, length = 20)
  private UserType userType;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Builder
  private User(
      String name,
      String email,
      String phone,
      String passwordHash,
      UserType userType,
      Instant createdAt) {
    this.name = name;
    this.email = email;
    this.phone = phone;
    this.passwordHash = passwordHash;
    this.userType = userType;
    this.createdAt = createdAt;
  }

  public static User create(
      String name, String email, String phone, String passwordHash, UserType userType) {
    return User.builder()
        .name(name)
        .email(email)
        .phone(phone)
        .passwordHash(passwordHash)
        .userType(userType)
        .createdAt(Instant.now())
        .build();
  }
}
