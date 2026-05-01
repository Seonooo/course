package com.example.course.course.controller;

import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

import com.example.course.course.domain.CourseSort;

/**
 * {@code ?sort=recent} 같은 소문자 쿼리 파라미터를 {@link CourseSort} enum으로 변환한다. Spring 기본 enum 변환기는 대소문자를
 * 구분하므로(=valueOf 직접 호출) 명세(api-spec.md)의 소문자 표기와 호환을 위해 명시적으로 등록한다.
 */
@Component
public class CourseSortConverter implements Converter<String, CourseSort> {

  @Override
  public CourseSort convert(String source) {
    return CourseSort.valueOf(source.toUpperCase());
  }
}
