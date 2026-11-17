package com.axportal.task.dto;

import jakarta.validation.constraints.NotNull;

/** TSK06 리더 확인. */
public record TaskReviewRequest(@NotNull Integer version) {
}