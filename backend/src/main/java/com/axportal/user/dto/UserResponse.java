package com.axportal.user.dto;

import com.axportal.user.domain.UserStatus;
import java.util.List;

/** 명세 15절 User. PENDING 은 roles 가 빈 배열이다. */
public record UserResponse(
        String id,
        String name,
        String email,
        UserStatus status,
        String orgUnitId,
        List<String> areaIds,
        List<RoleAssignmentResponse> roles,
        int version) {
}