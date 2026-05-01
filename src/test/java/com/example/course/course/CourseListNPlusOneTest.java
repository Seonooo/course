package com.example.course.course;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.stream.IntStream;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.example.course.course.domain.Course;
import com.example.course.course.domain.CourseSort;
import com.example.course.course.repository.CourseRepository;
import com.example.course.course.service.CourseService;
import com.example.course.user.domain.User;
import com.example.course.user.domain.UserType;
import com.example.course.user.dto.SignUpRequest;
import com.example.course.user.repository.UserRepository;
import com.example.course.user.service.UserService;

@SpringBootTest
class CourseListNPlusOneTest {

  @Autowired private CourseService courseService;
  @Autowired private UserService userService;
  @Autowired private UserRepository userRepository;
  @Autowired private CourseRepository courseRepository;
  @Autowired private EntityManager entityManager;

  private SessionFactory sessionFactory() {
    EntityManagerFactory emf = entityManager.getEntityManagerFactory();
    return emf.unwrap(SessionFactory.class);
  }

  @BeforeEach
  void setup() {
    Long instructorId =
        userService
            .signUp(
                new SignUpRequest(
                    "김강사", "inst@x.com", "010-1111-1111", "Pass12", UserType.INSTRUCTOR))
            .id();
    User instructor = userRepository.findById(instructorId).orElseThrow();
    IntStream.range(0, 25)
        .forEach(
            i ->
                courseRepository.save(
                    Course.builder()
                        .title("C" + i)
                        .maxCapacity(10)
                        .price(1000)
                        .enrollmentCount(0)
                        .instructor(instructor)
                        .createdAt(Instant.now())
                        .build()));
  }

  @AfterEach
  void cleanup() {
    courseRepository.deleteAll();
    userRepository.deleteAll();
  }

  @Test
  @DisplayName("[SC-COURSE-LIST-NPLUS1-01] 강의 목록 조회는 정확히 2 쿼리(content 1 + count 1)만 발행")
  void list_N_plus_1_미발생_검증() {
    Statistics stats = sessionFactory().getStatistics();
    stats.setStatisticsEnabled(true);
    stats.clear();

    courseService.getCourses(0, 20, CourseSort.RECENT);

    long queryCount = stats.getPrepareStatementCount();
    assertThat(queryCount).as("DTO Projection으로 N+1 미발생 — 정확히 2 쿼리(content + count)").isEqualTo(2L);
  }
}
