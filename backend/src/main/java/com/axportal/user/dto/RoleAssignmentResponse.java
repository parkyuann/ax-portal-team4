package com.axportal.user.dto;

import com.axportal.user.domain.Role;
import com.axportal.user.domain.ScopeType;

/**
 * 명세 15절 RoleAssignment.
 * DB는 scope_org_unit_id / scope_area_id 두 컬럼이지만, API는 scopeId 하나로 합친다.
 *
 * businessId는 명세 모델에 없는 필드다. 이게 없으면 프런트가 "이 역할이 어느 사업
 * 것인지"를 알 수 없어 사업을 고른 뒤 역할을 거를 수 없다. 서버는 AUTH07에서 사업과
 * 역할의 짝을 검사하므로, 프런트가 짝을 모르면 조합을 찍어 보내고 422를 받게 된다.
 *
 * GLOBAL 역할(관리자)은 null이다. 특정 사업에 묶이지 않고 모든 사업에서 쓸 수 있다.
 */
public record RoleAssignmentResponse(
        String id,
        Role role,
        ScopeType scopeType,
        String scopeId,
        String businessId) {
}