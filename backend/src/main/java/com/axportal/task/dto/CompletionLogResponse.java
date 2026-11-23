package com.axportal.task.dto;

import com.axportal.task.domain.CompletionLog;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * 명세 15절 CompletionLog.
 *
 * actor의 이름은 actor_id로 users를 조인한 현재 이름이다. 이름이 바뀌면 과거
 * 기록의 표시도 함께 바뀐다. 명세가 스냅샷을 보장하지 않는다고 적어 두었다.
 *
 * action은 DB의 다섯 값을 그대로 내보낸다. 명세 모델에는 COMPLETE·CANCEL·REVIEW
 * 셋만 적혀 있으나 ck_completion_logs_action에는 REVIEW_CANCEL과 NOTE도 있다.
 * 기록을 지우지 않는 구조라 빼고 보내면 이력이 비어 보인다.
 */
public record CompletionLogResponse(
        String id,
        String taskId,
        String courseId,
        String taskTitle,
        CompletionLog.Action action,
        String actedAs,
        Actor actor,
        OffsetDateTime createdAt,
        String memo,
        LocalDate rawDate,
        LocalDate dueDate,
        OffsetDateTime reviewedAt) {

    public record Actor(String id, String name) {
    }
}