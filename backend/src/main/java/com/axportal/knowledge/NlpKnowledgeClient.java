package com.axportal.knowledge;

import java.util.List;

/**
 * 지식(Q&A·의도·예시)을 NLP 검색 색인에 맞추는 창구.
 *
 * 명세 NLP05·06·08·09는 저장이 곧 검색 반영이라고 정한다. 그래서 저장과 같은
 * 트랜잭션 안에서 부르고, 실패하면 호출한 쪽이 저장을 되돌린다.
 *
 * 같은 값을 여러 번 보내도 결과가 같아야 한다(upsert). active=false를 보내면 검색에서
 * 빠져야 한다. 구현은 실패를 NlpKnowledgeException으로 올린다.
 */
public interface NlpKnowledgeClient {

    /** Q&A 한 건을 색인에 넣거나 갱신한다. 본문(question·answer)은 로그에 남기지 않는다. */
    void syncQa(QaIndexEntry entry);

    /** 의도의 이름·대상·활성 상태를 색인에 맞춘다. */
    void syncIntent(IntentIndexEntry entry);

    /** 의도 예시 한 건을 색인에 넣거나 갱신한다. 비활성이면 검색에서 빠져야 한다. */
    void syncExample(ExampleIndexEntry entry);

    /**
     * 그 사업의 활성 예시 전체를 NLP에 준비시킨다(POST /internal/ask/prepare).
     *
     * 변경분이 아니라 전체 목록이어야 한다. NLP는 받은 목록으로 그 사업의 검색 대상을
     * 통째로 바꾸므로, 한 건만 보내면 나머지가 검색에서 빠진다. active가 false인 항목은
     * 구현이 걸러서 보내지 않는다. 저장과 같은 트랜잭션 안에서 부르고, 실패하면 호출한
     * 쪽이 저장을 되돌린다.
     *
     * 기본 구현은 아무것도 하지 않는다. 기존 구현과 테스트용 가짜 구현이 깨지지 않게 하려는 것이다.
     */
    default void prepareExamples(Long businessId, List<ExampleIndexEntry> examples) {
    }

    record QaIndexEntry(Long id, Long businessId, String key, String question, String answer,
                        Long documentId, Integer page, boolean active) {
    }

    /** targetType은 QA·DOC·SCREEN이고 targetKey는 그 종류에 맞는 값이다. */
    record IntentIndexEntry(Long id, Long businessId, String key, String name,
                            String targetType, String targetKey, boolean active) {
    }

    record ExampleIndexEntry(Long id, Long intentId, Long businessId, String question,
                             boolean active) {
    }

    /** 색인에 닿지 못했거나 NLP가 거부했다. */
    class NlpKnowledgeException extends RuntimeException {
        public NlpKnowledgeException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}