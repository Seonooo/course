package com.example.course.course.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.course.common.dto.PageResponse;
import com.example.course.common.exception.ForbiddenException;
import com.example.course.common.exception.UnauthorizedException;
import com.example.course.course.domain.Course;
import com.example.course.course.domain.CourseSort;
import com.example.course.course.dto.CourseListItem;
import com.example.course.course.dto.CourseResponse;
import com.example.course.course.dto.CreateCourseRequest;
import com.example.course.course.repository.CourseRepository;
import com.example.course.user.domain.User;
import com.example.course.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CourseService {

  private final CourseRepository courseRepository;
  private final UserRepository userRepository;

  @Transactional
  public CourseResponse createCourse(Long userId, CreateCourseRequest request) {
    User instructor =
        userRepository
            .findById(userId)
            .orElseThrow(() -> new UnauthorizedException("회원 정보를 확인할 수 없습니다."));
    if (!instructor.getUserType().canCreateCourse()) {
      throw new ForbiddenException("강사만 강의를 등록할 수 있습니다.");
    }
    Course course =
        Course.create(request.title(), request.maxCapacity(), request.price(), instructor);
    Course saved = courseRepository.save(course);
    return CourseResponse.from(saved);
  }

  @Transactional(readOnly = true)
  public PageResponse<CourseListItem> getCourses(int page, int size, CourseSort sort) {
    Pageable pageable = PageRequest.of(page, size, sort.sortObject());
    Page<CourseListItem> result =
        sort == CourseSort.RATE
            ? courseRepository.findCourseListItemsByRate(pageable)
            : courseRepository.findCourseListItems(pageable);
    return PageResponse.from(result);
  }
}
