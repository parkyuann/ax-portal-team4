package com.axportal.knowledge.dto;

import com.axportal.knowledge.domain.IntentTargetType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * NLP02 의도 등록. 명세 IntentWrite다.
 *
 * targetKey는 targetType에 따라 뜻이 달라서 해석은 서비스가 한다.
 * QA는 같은 사업의 Q&A 키, DOC는 문서 id 문자열, SCREEN은 내부 경로다.
 */
public record IntentWriteRequest(
        @NotBlank String businessId,
        @NotBlank @Size(max = 100) String key,
        @NotBlank @Size(max = 200) String name,
        @NotNull IntentTargetType targetType,
        @NotBlank @Size(max = 500) String targetKey,
        Boolean active) {
}