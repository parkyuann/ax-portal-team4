package com.axportal.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * USR05 거절 요청.
 * version은 사용자가 아니라 가입 신청의 버전이다. 응답도 SignupApplication 이다.
 */
public record UserRejectRequest(
        @NotBlank @Size(max = 2000) String reason,
        @NotNull Integer version) {
}