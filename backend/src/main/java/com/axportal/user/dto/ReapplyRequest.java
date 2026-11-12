package com.axportal.user.dto;

import jakarta.validation.constraints.NotNull;

/**
 * AUTH10 재신청 요청.
 * version은 AUTH08로 받은 신청의 version이다.
 * 그 사이 다른 처리가 있었으면 값이 달라져 409로 막힌다.
 *
 * 조직과 영역은 사전등록에서 온 배정 사실이라 신청자가 고르지 않는다.
 * 재신청은 같은 내용으로 다시 검토해 달라는 요청이다.
 */
public record ReapplyRequest(@NotNull Integer version) {
}