package com.axportal.lookup.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * LST06. businessId와 code는 바꾸지 않는다. 누락된 필드는 유지한다.
 * isPublic은 org-units, allowCrossAreaRead는 areas에만 쓴다.
 * 해당 없는 kind에 보내면 422 VALIDATION_ERROR로 거부한다 (fields[].code=NOT_APPLICABLE).
 *
 * active·order·isPublic·allowCrossAreaRead는 래퍼 타입이어야 한다.
 * boolean·int로 두면 누락 시 false·0이 채워져 기존 값을 덮어쓴다.
 */
public record LookupPatchRequest(
        @Size(max = 200) String name,
        Boolean active,
        Integer order,
        Boolean isPublic,
        Boolean allowCrossAreaRead,
        @NotNull Integer version) {
}