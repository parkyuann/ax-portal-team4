package com.axportal.document.dto;

import com.axportal.document.DocumentEditions;
import com.axportal.document.domain.IndexStatus;
import com.axportal.document.domain.SourceType;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * 명세 15절 Document 모델.
 *
 * storagePath는 넣지 않는다. 파일 경로를 그대로 내보내지 않는다(명세 DOC02).
 * 파일은 DOC03으로만 받는다.
 */
public record DocumentResponse(
        String id,
        String businessId,
        String title,
        String typeId,
        LocalDate effectiveDate,
        SourceType sourceType,
        String url,
        String fileName,
        Long fileSize,
        Integer pageCount,
        IndexStatus indexStatus,
        OffsetDateTime fileReplacedAt,
        OffsetDateTime fileRemovedAt,
        boolean active,
        int version,
        OffsetDateTime createdAt,
        DocumentEditions.State editionState) {
}
