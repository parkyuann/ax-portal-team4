package com.axportal.knowledge.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * NLP08 Q&A 등록. 명세 QAWrite다.
 *
 * answer는 명세에 길이 상한이 없어 제한하지 않는다. 컬럼도 text다.
 * 문서와 쪽의 관계는 서비스가 본다. 문서가 없으면 page는 null이어야 한다.
 */
public record QaWriteRequest(
        @NotBlank String businessId,
        @NotBlank @Size(max = 100) String key,
        @NotBlank @Size(max = 1000) String question,
        @NotBlank String answer,
        String documentId,
        @Min(1) Integer page,
        Boolean active) {
}
