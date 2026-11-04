package com.axportal.lookup.dto;

/** 명세 15절 Business. DB 컬럼은 display_order 지만 API 필드명은 order 다. */
public record BusinessResponse(
        String id,
        String code,
        String name,
        boolean active,
        int order,
        int version) {
}