package com.axportal.course.dto;

/**
 * CRS03 응답. 명세가 생성된 할 일 수를 함께 돌려주라고 한다.
 * 템플릿이 없거나 전부 내려가 있으면 0이다.
 */
public record CourseCreateResponse(CourseResponse course, int generatedTaskCount) {
}