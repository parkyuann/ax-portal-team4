package com.axportal.ask;

import java.util.List;

/**
 * 물어보기 질문을 NLP 검색에 넘기고 후보를 받는다.
 *
 * NLP가 주는 것은 점수가 붙은 후보뿐이다. 어떤 답을 보일지는 서비스가 정한다. 후보가
 * 가리키는 의도와 대상은 NLP 색인 시점의 것이라 낡았을 수 있으므로, 서비스가 응답을
 * 만들 때마다 현재 DB로 다시 확인한다(명세 ASK01·ASK02).
 *
 * 통신은 포털 → NLP 단방향이다. 닿지 못하면 NlpSearchException을 던진다.
 */
public interface NlpSearchClient {

    SearchResult search(Long businessId, String question);

    /** 점수는 0~1이다. 의도 후보와 문서 구절은 각각 점수 내림차순이 아니어도 된다. */
    record SearchResult(List<IntentHit> intents,
                        List<PassageHit> passages,
                        String modelVersion,
                        String contentVersion) {

        public SearchResult {
            intents = intents == null ? List.of() : List.copyOf(intents);
            passages = passages == null ? List.of() : List.copyOf(passages);
        }

        public static SearchResult empty() {
            return new SearchResult(List.of(), List.of(), null, null);
        }
    }

    record IntentHit(Long intentId, double score) {
    }

    record PassageHit(Long documentId, int page, String excerpt, double score) {
    }

    class NlpSearchException extends RuntimeException {
        public NlpSearchException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}