package com.axportal.course.domain;

/**
 * 과정 길이 구분. DB의 ck_courses_length_type 제약과 이름이 같아야 한다.
 *
 * 템플릿의 offsetLong·offsetShort 중 어느 쪽을 쓸지 고르는 값이다(명세 16절).
 */
public enum CourseLength {
    LONG,
    SHORT
}