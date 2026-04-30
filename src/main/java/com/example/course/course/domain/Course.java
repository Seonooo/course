package com.example.course.course.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import com.example.course.user.domain.User;

import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "courses")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Course {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, length = 100)
  private String title;

  @Column(name = "max_capacity", nullable = false)
  private int maxCapacity;

  @Column(nullable = false)
  private int price;

  @Column(name = "enrollment_count", nullable = false)
  private int enrollmentCount;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "instructor_id", nullable = false)
  private User instructor;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Builder
  private Course(
      String title,
      int maxCapacity,
      int price,
      int enrollmentCount,
      User instructor,
      Instant createdAt) {
    this.title = title;
    this.maxCapacity = maxCapacity;
    this.price = price;
    this.enrollmentCount = enrollmentCount;
    this.instructor = instructor;
    this.createdAt = createdAt;
  }

  public static Course create(String title, int maxCapacity, int price, User instructor) {
    return Course.builder()
        .title(title)
        .maxCapacity(maxCapacity)
        .price(price)
        .enrollmentCount(0)
        .instructor(instructor)
        .createdAt(Instant.now())
        .build();
  }
}
