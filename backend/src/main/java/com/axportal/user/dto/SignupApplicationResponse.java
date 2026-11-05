package com.axportal.user.dto;

import com.axportal.user.domain.Role;
import com.axportal.user.domain.SignupApplicationStatus;
import java.time.OffsetDateTime;

/**
 * 명세 15절 SignupApplication.
 * PENDING은 reviewedAt·rejectionReason이 null 이고, REJECTED는 둘 다 채워진다.
 */
public record SignupApplicationResponse(
        SignupApplicationStatus status,
        OrgUnitRef orgUnit,
        Role requestedRole,
        OffsetDateTime appliedAt,
        OffsetDateTime reviewedAt,
        String rejectionReason,
        int version) {

    public record OrgUnitRef(String id, String name) {
    }
}