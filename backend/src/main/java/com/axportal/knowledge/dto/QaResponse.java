package com.axportal.knowledge.dto;

/** 명세 15절 QA 모델. DB의 qa_key와 page_no는 key와 page로 나간다. */
public record QaResponse(
        String id,
        String businessId,
        String key,
        String question,
        String answer,
        String documentId,
        Integer page,
        boolean active,
        int version) {
}
