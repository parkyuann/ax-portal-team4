package com.axportal.user.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/** USR03 승인 요청. roles 와 areaIds 는 비어 있어도 되지만 null 은 안 된다. */
public record UserApproveRequest(
        @NotNull @Valid List<RoleAssignmentInput> roles,
        String orgUnitId,
        @NotNull List<String> areaIds,
        @NotNull Integer version) {
}