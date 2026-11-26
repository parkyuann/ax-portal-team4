package com.axportal.course.dto;

import com.axportal.course.domain.CourseLength;
import com.axportal.course.dto.CourseWriteRequest.AssigneeGroup;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

/**
 * CRS04 과정 수정.
 *
 * 명세 15절 CoursePatch: businessId와 externalKey는 바꿀 수 없다. 외부 키는 운영 측
 * 시스템과 맞춘 식별자라 바뀌면 가져오기가 같은 과정을 못 찾는다.
 *
 * 보내지 않은 필드는 그대로 둔다. 템플릿 수정(TPL04)과 달리 명시 null로 해제하는
 * 필드가 없어 세터 호출 여부 플래그가 필요 없다. 여기 필드는 전부 DB에서 NOT NULL이고,
 * assignees는 null이 "생략"이라 유지로 읽으면 된다.
 *
 * lengthType은 받아도 쓰지 않는다. 서버가 기간으로 정한다(운영 측 질의응답 42번).
 */
public record CoursePatchRequest(
        @Size(max = 200) String name,
        LocalDate startDate,
        LocalDate endDate,
        @Min(0) Integer capacity,
        CourseLength lengthType,
        String orgUnitId,
        List<@Valid AssigneeGroup> assignees,
        @NotNull Integer version) {
}