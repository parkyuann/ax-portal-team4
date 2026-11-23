package com.axportal.document.domain;

/**
 * 마지막 색인 시도의 결과다. 검색 가능 여부와는 별개다(명세 15절).
 *
 * 교체 색인이 실패해 FAILED가 되어도 이전 색인이 남아 있으면 그 문서는 계속 검색된다.
 * 지금 검색이 쓰는 색인은 documents.current_index_version_id가 가리킨다.
 *
 * LINK 문서는 색인 대상이 아니라 NONE으로 둔다. V3의 ck_documents_link_not_indexed가
 * 이것을 DB에서도 막는다.
 */
public enum IndexStatus {
    NONE,
    QUEUED,
    PROCESSING,
    READY,
    NO_TEXT,
    FAILED
}