package com.axportal.lookup.dto;

/**
 * 명세 15절 Lookup. kind 마다 붙는 필드가 다르다.
 * org-units는 isPublic, areas는 allowCrossAreaRead, document-types는 둘 다 없다.
 * 해당 없는 쪽은 null 로 내보낸다.
 */
public record LookupResponse(
        String id,
        String businessId,
        String code,
        String name,
        boolean active,
        int order,
        int version,
        Boolean isPublic,
        Boolean allowCrossAreaRead) {
}