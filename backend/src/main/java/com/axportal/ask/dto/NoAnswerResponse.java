package com.axportal.ask.dto;

import com.axportal.ask.domain.QuestionLog.FeedbackKind;

/** ASK03 응답. */
public record NoAnswerResponse(String id, boolean noAnswer, FeedbackKind feedbackKind) {
}
