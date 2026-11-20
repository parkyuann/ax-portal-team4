package com.axportal.ask.dto;

import jakarta.validation.constraints.NotBlank;

/** ASK02 요청. 서버가 그 질문에 보여 준 후보 중 하나여야 한다. */
public record AskSelectionRequest(@NotBlank String intentId) {
}