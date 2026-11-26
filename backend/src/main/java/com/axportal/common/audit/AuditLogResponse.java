package com.axportal.common.audit;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 명세 15절 AuditLog. id는 문자열이다.
 * actorId가 null이면 시스템 작업이다. businessId는 사업에 속하지 않는 작업이면 null이다.
 */
public record AuditLogResponse(
        String id,
        String businessId,
        String action,
        String targetType,
        String targetId,
        String actorId,
        OffsetDateTime createdAt,
        List<AuditChange> changes) {
}
