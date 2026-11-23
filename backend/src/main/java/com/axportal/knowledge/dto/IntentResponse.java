package com.axportal.knowledge.dto;

import com.axportal.knowledge.domain.IntentTargetType;

/**
 * 명세 15절 Intent 모델.
 *
 * targetKey는 저장된 대상 컬럼에서 거꾸로 만든다. QA는 qa_key, DOC는 문서 id 문자열,
 * SCREEN은 경로다.
 */
public record IntentResponse(
        String id,
        String businessId,
        String key,
        String name,
        IntentTargetType targetType,
        String targetKey,
        boolean active,
        int version) {
}