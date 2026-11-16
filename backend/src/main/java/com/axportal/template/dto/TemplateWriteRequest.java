package com.axportal.template.dto;

import com.axportal.template.domain.TemplateBase;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * TPL03 템플릿 등록.
 *
 * 명세 15절 TemplateWrite: id·version을 뺀 나머지가 필수이고,
 * offsetLong·offsetShort·documentId·performer·system은 null,
 * tags는 빈 배열, active는 true가 기본이다.
 *
 * offset 범위 -3660~3660은 명세의 제안값이다. 10년치 일수라 실수로 큰 수를
 * 넣는 것을 막는 선이다.
 */
public record TemplateWriteRequest(
        @NotBlank String businessId,
        @NotBlank @Size(max = 100) String key,
        @NotBlank @Size(max = 200) String name,
        @NotBlank @Size(max = 100) String stage,
        @NotBlank String areaId,
        List<@Size(max = 100) String> tags,
        @NotNull TemplateBase base,
        @NotNull @Min(-3660) @Max(3660) Integer offset,
        @Min(-3660) @Max(3660) Integer offsetLong,
        @Min(-3660) @Max(3660) Integer offsetShort,
        @Size(max = 200) String performer,
        @Size(max = 200) String system,
        String documentId,
        Boolean needsReview,
        Boolean active) {
}
