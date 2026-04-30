package com.example.course.course.domain;

import org.springframework.data.domain.Sort;

public enum CourseSort {
  RECENT,
  POPULAR,
  RATE;

  public static CourseSort from(String value) {
    if (value == null || value.isBlank()) return RECENT;
    return CourseSort.valueOf(value.toUpperCase());
  }

  public Sort sortObject() {
    // 다단 tiebreaker: 1차 키 동률 시 created_at DESC → id DESC로 결정적 순서 보장.
    // 페이지네이션 안정성 + 사용자 직관(같은 신청자 수면 최근 등록순) 부합.
    return switch (this) {
      case RECENT ->
          Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id"));
      case POPULAR ->
          Sort.by(Sort.Direction.DESC, "enrollmentCount")
              .and(Sort.by(Sort.Direction.DESC, "createdAt"))
              .and(Sort.by(Sort.Direction.DESC, "id"));
      case RATE -> Sort.unsorted(); // RATE는 Repository에서 명시적 ORDER BY (계산 컬럼)
    };
  }
}
