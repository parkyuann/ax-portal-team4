package com.axportal.document.index.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 작업 상태 조회 응답.
 * status = QUEUED | PROCESSING | READY | NO_TEXT | FAILED
 *
 * indexVersionId는 READY일 때 활성 색인을 가리킨다. 포털은 이 값을
 * documents.current_index_version_id에 저장한다. 나중에 다시 조회하면
 * 그사이 색인이 갱신됐을 때 다른 버전을 가리키므로 전환 시점의 값을 쓴다.
 * 문자열로 둔 이유는 형식을 NLP가 정하기 때문이다. 숫자가 와도 그대로 받는다.
 *
 * ignoreUnknown을 켠 이유는 application.properties의
 * fail-on-unknown-properties가 전역이라서다. 그 설정은 우리 API가 받는 요청을
 * 엄격하게 보려는 것이고(명세 1.1), 우리가 버전을 통제하지 못하는 NLP 응답까지
 * 깨뜨릴 이유는 없다. NLP가 필드를 하나 더해도 색인이 멈추지 않아야 한다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record JobStatus(
        String status,
        String message,
        String indexVersionId,
        Integer chunkCount,
        Integer pageCount,
        String embeddingModel,
        String embeddingModelRevision,
        Integer embeddingDim) {
}