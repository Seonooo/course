package com.example.course.enrollment.domain;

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
import jakarta.persistence.UniqueConstraint;

import com.example.course.course.domain.Course;
import com.example.course.user.domain.User;

import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(
    name = "enrollments",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uk_enrollments_user_course",
            columnNames = {"user_id", "course_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Enrollment {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "user_id", nullable = false)
  private User user;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "course_id", nullable = false)
  private Course course;

  @Column(name = "enrolled_at", nullable = false)
  private Instant enrolledAt;

  @Builder
  private Enrollment(User user, Course course, Instant enrolledAt) {
    this.user = user;
    this.course = course;
    this.enrolledAt = enrolledAt;
  }

  public static Enrollment create(User user, Course course) {
    return Enrollment.builder().user(user).course(course).enrolledAt(Instant.now()).build();
  }
}
