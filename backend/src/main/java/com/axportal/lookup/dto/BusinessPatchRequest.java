package com.axportal.lookup.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * LST04. code는 바꾸지 않는다. 누락된 필드는 유지한다.
 *
 * active·order는 래퍼 타입이어야 한다.
 * boolean·int로 두면 누락 시 false·0이 채워져 기존 값을 덮어쓴다.
 */
public record BusinessPatchRequest(
        @Size(max = 200) String name,
        Boolean active,
        Integer order,
        @NotNull Integer version) {
}