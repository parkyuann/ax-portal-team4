package com.axportal.user.dto;

import com.axportal.user.domain.Role;
import com.axportal.user.domain.ScopeType;
import jakarta.validation.constraints.NotNull;

/** 명세 15절 RoleAssignmentInput. 읽기용 RoleAssignment 에서 id 를 뺀 모양. */
public record RoleAssignmentInput(
        @NotNull Role role,
        @NotNull ScopeType scopeType,
        String scopeId) {
}