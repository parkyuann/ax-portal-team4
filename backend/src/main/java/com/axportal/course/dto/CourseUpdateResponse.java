package com.axportal.course.dto;

/**
 * CRS04 응답.
 *
 * @param recalculatedCount       마감을 다시 계산한 미완료 할 일 수
 * @param preservedCompletedCount 완료라서 원 마감을 지킨 할 일 수
 */
public record CourseUpdateResponse(CourseResponse course,
                                   int recalculatedCount,
                                   int preservedCompletedCount) {
}