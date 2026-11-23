package com.axportal.template.dto;

import com.axportal.template.domain.TemplateBase;
import java.util.List;

/**
 * 명세 15절 TaskTemplate.
 * DB 컬럼명과 다른 이름을 쓴다. key→template_key, base→base_type,
 * offset→offset_days, system→system_name.
 */
public record TaskTemplateResponse(
        String id,
        String businessId,
        String key,
        String name,
        String stage,
        String areaId,
        List<String> tags,
        TemplateBase base,
        int offset,
        Integer offsetLong,
        Integer offsetShort,
        String performer,
        String system,
        String documentId,
        boolean needsReview,
        boolean active,
        int version) {
}
