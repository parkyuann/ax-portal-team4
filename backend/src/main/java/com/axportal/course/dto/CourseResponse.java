package com.axportal.course.dto;

import com.axportal.course.domain.CourseLength;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** 명세 15절 Course. */
public record CourseResponse(
        String id,
        String businessId,
        String externalKey,
        String name,
        LocalDate startDate,
        LocalDate endDate,
        int capacity,
        CourseLength lengthType,
        String orgUnitId,
        List<AssigneeGroup> assignees,
        int version,
        OffsetDateTime updatedAt,
        OffsetDateTime lastImportedAt) {

    public record AssigneeGroup(String areaId, List<String> userIds) {
    }
}