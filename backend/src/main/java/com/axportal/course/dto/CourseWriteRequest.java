package com.axportal.course.dto;

import com.axportal.course.domain.CourseLength;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

/**
 * CRS03 과정 등록.
 *
 * 명세 15절 CourseWrite: id·version을 뺀 나머지가 필수다. 담당자가 없는 영역은
 * 목록에서 빼거나 userIds를 빈 배열로 보낸다. 한 영역에 여러 명을 넣을 수 있다.
 *
 * lengthType은 받아도 쓰지 않는다. 서버가 기간으로 정한다(운영 측 질의응답 42번).
 */
public record CourseWriteRequest(
        @NotBlank String businessId,
        @NotBlank @Size(max = 100) String externalKey,
        @NotBlank @Size(max = 200) String name,
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate,
        @NotNull @Min(0) Integer capacity,
        CourseLength lengthType,
        @NotBlank String orgUnitId,
        @NotNull List<@Valid AssigneeGroup> assignees) {

    public record AssigneeGroup(
            @NotBlank String areaId,
            @NotNull List<String> userIds) {
    }
}