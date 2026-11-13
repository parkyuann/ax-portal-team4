package com.axportal.document.index.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

/**
 * NLP로 보내는 색인 요청.
 *
 * PDF 자체는 보내지 않는다. storagePath로 파일 위치만 알려준다.
 * 제목과 원본 파일명은 보내지 않는다. 개인정보가 들어갈 수 있고
 * 색인에는 쪽 텍스트만 쓰인다.
 * businessId·조직·영역 같은 권한 정보도 보내지 않는다.
 * 검색 권한 필터는 포털이 SQL에서 걸기 때문이다.
 *
 * 제약을 단 이유는 이 레코드가 수동 트리거의 요청 본문이기도 해서다.
 * 관리자가 보내는 값이라 빈 경로나 음수 버전이 그대로 NLP까지 가면 안 된다.
 * 스케줄러가 붙어 포털이 직접 만들게 되면 검사는 그대로 두고 통과만 한다.
 */
public record IndexRequest(
        @NotBlank String documentId,
        @Positive int fileVersion,
        @NotBlank String storagePath,
        @NotBlank String fileHash,
        @Positive long fileSize) {
}