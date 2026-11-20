package com.axportal.ask.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** ASK01 요청. question은 앞뒤 공백을 지운 뒤 1~1000자다. */
public record AskRequest(
        @NotBlank String businessId,
        @NotBlank @Size(max = 1000) String question) {
}