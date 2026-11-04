package com.axportal.user.dto;

import com.axportal.user.domain.Role;
import com.axportal.user.domain.ScopeType;

/**
 * 명세 15절 RoleAssignment.
 * DB는 scope_org_unit_id / scope_area_id 두 컬럼이지만, API는 scopeId 하나로 합친다.
 */
public record RoleAssignmentResponse(
        String id,
        Role role,
        ScopeType scopeType,
        String scopeId) {
}