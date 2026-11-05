package com.axportal.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * AUTH10 재신청 요청.
 * orgUnitId는 AUTH09로 받은 목록에서 고른 조직이다.
 * version은 AUTH08로 받은 신청의 version이다.
 * 그 사이 다른 처리가 있었으면 값이 달라져 409로 막힌다.
 */
public record ReapplyRequest(
        @NotBlank String orgUnitId,
        @NotNull Integer version) {
}