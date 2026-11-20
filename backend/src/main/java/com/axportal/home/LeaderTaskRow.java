package com.axportal.home;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * 리더 홈의 집계에 필요한 값만 읽은 행. 엔티티 전체를 읽지 않으려는 것이다.
 * 상시 업무는 dueDate가 null이다.
 */
public record LeaderTaskRow(Long id, Long courseId, LocalDate dueDate,
                            OffsetDateTime completedAt, OffsetDateTime reviewedAt,
                            boolean needsReview, OffsetDateTime createdAt) {

    public boolean done() {
        return completedAt != null;
    }

    /** 완료됐고 확인이 필요한데 아직 확인하지 않았다. */
    public boolean awaitingReview() {
        return done() && needsReview && reviewedAt == null;
    }
}