package com.example.course.course.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.example.course.course.domain.Course;
import com.example.course.course.dto.CourseListItem;

public interface CourseRepository extends JpaRepository<Course, Long> {

  @Query(
      """
      SELECT new com.example.course.course.dto.CourseListItem(
        c.id, c.title, c.price, c.maxCapacity, c.enrollmentCount,
        new com.example.course.course.dto.InstructorSummary(u.id, u.name),
        c.createdAt)
      FROM Course c JOIN c.instructor u
      """)
  Page<CourseListItem> findCourseListItems(Pageable pageable);

  @Query(
      """
      SELECT new com.example.course.course.dto.CourseListItem(
        c.id, c.title, c.price, c.maxCapacity, c.enrollmentCount,
        new com.example.course.course.dto.InstructorSummary(u.id, u.name),
        c.createdAt)
      FROM Course c JOIN c.instructor u
      ORDER BY (c.enrollmentCount * 1.0 / c.maxCapacity) DESC, c.createdAt DESC, c.id DESC
      """)
  Page<CourseListItem> findCourseListItemsByRate(Pageable pageable);

  @Modifying(clearAutomatically = true)
  @Query(
      """
      UPDATE Course c
         SET c.enrollmentCount = c.enrollmentCount + 1
       WHERE c.id = :courseId
         AND c.enrollmentCount < c.maxCapacity
      """)
  int increaseEnrollmentCount(@Param("courseId") Long courseId);
}
