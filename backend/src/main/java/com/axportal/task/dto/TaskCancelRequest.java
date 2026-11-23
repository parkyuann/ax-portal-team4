package com.axportal.task.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * TSK05 완료 취소.
 *
 * memo는 필수 취소 사유다(명세 2026-11-04 결정). 앞뒤 공백을 지운 뒤 빈 값이면
 * 거부하고 최대 1,000자다. 이 제한이 공통 메모 길이 제안보다 우선한다.
 */
public record TaskCancelRequest(
        @NotBlank @Size(max = 1000) String memo,
        @NotNull Integer version) {
}