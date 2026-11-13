package com.axportal.user.dto;

import com.axportal.user.domain.UserStatus;

/**
 * USR01 조회 조건.
 * 전부 선택이며 null은 그 항목으로 거르지 않는다는 뜻이다.
 */
public record UserSearchQuery(
        UserStatus status,
        String q,
        String orgUnitId,
        String areaId) {
}