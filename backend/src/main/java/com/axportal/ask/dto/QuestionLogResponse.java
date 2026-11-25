package com.axportal.ask.dto;

import com.axportal.ask.domain.QuestionLog.FeedbackKind;
import java.time.OffsetDateTime;

/**
 * 명세 15절 QuestionLog. id는 문자열이다.
 * 질문한 사람(user_id)과 모델·콘텐츠 버전은 명세에 없어 싣지 않는다.
 */
public record QuestionLogResponse(
        String id,
        String businessId,
        String question,
        String resultType,
        String intentId,
        boolean noAnswer,
        String selectedIntentId,
        String status,
        String resolution,
        String linkedIntentId,
        OffsetDateTime createdAt,
        int version,
        FeedbackKind feedbackKind) {
}
