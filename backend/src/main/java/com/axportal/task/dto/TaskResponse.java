package com.axportal.task.dto;

import com.axportal.task.domain.DeadlineState;
import com.axportal.task.domain.TaskStatus;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 명세 15절 Task.
 *
 * title은 생성 시점에 복사한 제목이고 templateName은 템플릿의 현재 이름이다.
 * 템플릿 이름을 바꾸면 둘이 달라진다. 화면이 보여 주는 기준은 title이다.
 *
 * deadlineState와 permissions는 저장값이 아니라 요청 시점에 계산한다.
 */
public record TaskResponse(
        String id,
        String businessId,
        String courseId,
        String courseName,
        String templateId,
        String templateName,
        String title,
        String areaId,
        List<String> assigneeIds,
        int cycleNo,
        LocalDate cycleStart,
        LocalDate cycleEnd,
        LocalDate baseDate,
        int offset,
        LocalDate rawDate,
        LocalDate dueDate,
        List<String> shiftReasons,
        TaskStatus status,
        DeadlineState deadlineState,
        boolean needsReview,
        String completedBy,
        OffsetDateTime completedAt,
        String reviewedBy,
        OffsetDateTime reviewedAt,
        String documentId,
        int version,
        OffsetDateTime updatedAt,
        Permissions permissions) {

    /**
     * 이 사람이 지금 할 수 있는 처리. 화면이 버튼을 보일지 정하는 데 쓴다.
     * 실제 허용 여부는 처리 API가 다시 검사한다. 화면 숨김은 권한이 아니다.
     */
    public record Permissions(boolean canComplete, boolean canCancel, boolean canReview) {
    }
}