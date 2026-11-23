package com.axportal.home;

import java.time.LocalDate;
import java.util.List;

/**
 * HOM02 응답. 마감 없는 상시 업무는 모든 건수와 진행률에서 뺀다.
 *
 * @param hasMore 과정 진행률이 최대 개수를 넘어 잘렸는지. 잘렸으면 과정 목록 API로 이어 본다
 */
public record LeaderHomeResponse(Counts counts, List<CourseProgress> courseProgress,
                                 boolean hasMore, List<WeeklyPoint> weeklyOverdue) {

    /** 지금 시점의 건수. overdue·dueSoon은 완료하지 않은 할 일만 센다. */
    public record Counts(int total, int done, int overdue, int dueSoon, int awaitingReview) {
    }

    /** 과정별 진행. 분모(total)가 0이면 progressRate는 0이다. */
    public record CourseProgress(String courseId, String courseName, int total, int done,
                                 int awaitingReview, double progressRate) {
    }

    /** 한 주의 끝 시점에 마감이 지났는데 끝나지 않은 할 일 수. */
    public record WeeklyPoint(LocalDate weekStart, LocalDate weekEnd, int overdue) {
    }
}