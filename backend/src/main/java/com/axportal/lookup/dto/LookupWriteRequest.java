package com.axportal.lookup.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * LST05. 명세 15절 LookupWrite.
 * isPublic은 org-units, allowCrossAreaRead는 areas에만 쓰인다.
 * 해당 없는 kind에 보내면 422 VALIDATION_ERROR로 거부한다.
 */
public record LookupWriteRequest(
        @NotBlank String businessId,
        @NotBlank @Size(max = 100) String code,
        @NotBlank @Size(max = 200) String name,
        Boolean active,
        Integer order,
        Boolean isPublic,
        Boolean allowCrossAreaRead) {
}