package com.axportal.user.dto;

import com.axportal.user.domain.Role;
import com.axportal.user.domain.SignupApplicationStatus;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 명세 15절 SignupApplication.
 * PENDING은 reviewedAt·rejectionReason이 null이고, REJECTED는 둘 다 채워진다.
 * areaIds는 사전등록에서 복사한 배정 영역이며 신청자가 입력하지 않는다.
 */
public record SignupApplicationResponse(
        SignupApplicationStatus status,
        OrgUnitRef orgUnit,
        List<String> areaIds,
        Role requestedRole,
        OffsetDateTime appliedAt,
        OffsetDateTime reviewedAt,
        String rejectionReason,
        int version) {

    public record OrgUnitRef(String id, String name) {
    }
}