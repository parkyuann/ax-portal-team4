package com.axportal.auth.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * AUTH07 컨텍스트 전환 요청.
 *
 * 두 필드가 합쳐서 "지금 컨텍스트는 이거다" 하나를 나타낸다. 부분 수정이 아니라
 * 통째로 지정하는 것이라, USR04와 달리 "안 보냄"과 "null"을 가를 필요가 없다.
 *
 * roleAssignmentId는 null을 허용한다. 소속 때문에 접근은 되지만 역할이 없는
 * 사업이 있어서 이다. 명세 요청 형식에는 null이 적혀 있지 않으나 UserContext의
 * activeRoleAssignmentId는 null을 허용하므로 모델 쪽을 따랐다.
 * 보내지 않은 경우도 null과 같게 본다.
 */
public record ContextRequest(
        @NotBlank String businessId,
        String roleAssignmentId) {
}