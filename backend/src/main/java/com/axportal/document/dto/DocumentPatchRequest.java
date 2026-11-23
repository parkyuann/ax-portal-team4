package com.axportal.document.dto;

import jakarta.validation.constraints.NotNull;

/**
 * DOC05 수정 요청.
 *
 * 보내지 않은 필드는 그대로 둔다. 해제할 수 있는 필드는 없다. 넷 다 DB에서 NOT NULL이라
 * 비울 수 없고, 명시 null은 생략과 같게 다룬다. 템플릿처럼 setter 호출 여부를 따로
 * 기억하지 않는 이유가 그것이다.
 *
 * 사업·출처·주소·파일은 받지 않는다. 파일 교체는 DOC06이다.
 */
public record DocumentPatchRequest(
        String title,
        String typeId,
        String effectiveDate,
        Boolean active,
        @NotNull Integer version) {
}