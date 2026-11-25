package com.axportal.user.dto;

import com.axportal.lookup.dto.BusinessResponse;
import java.util.List;

/**
 * 명세 15절 UserContext.
 * permissions 는 화면 표시용이며 서버 권한 검사를 대체하지 않는다.
 */
public record UserContextResponse(
        UserResponse user,
        List<BusinessResponse> availableBusinesses,
        String activeBusinessId,
        String activeRoleAssignmentId,
        List<String> permissions,
        boolean readOnly) {
}