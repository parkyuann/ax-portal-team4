package com.axportal.ask;

import java.util.List;

/**
 * 물어보기 질문을 NLP 검색에 넘기고 후보를 받는다.
 *
 * NLP가 주는 것은 점수가 붙은 후보뿐이다. 어떤 답을 보일지는 서비스가 정한다. 후보가
 * 가리키는 의도와 대상은 NLP 색인 시점의 것이라 낡았을 수 있으므로, 서비스가 응답을
 * 만들 때마다 현재 DB로 다시 확인한다(명세 ASK01·ASK02).
 *
 * 범위는 검색 전에 줄여서 보낸다. 전체에서 상위 후보를 뽑은 뒤에 거르면 허용된 후보가
 * 순위 밖으로 밀려 결과가 빈다. 그래서 허용 문서와 활성 예시를 요청에 싣는다.
 *
 * 통신은 포털 → NLP 단방향이다. 닿지 못하면 NlpSearchException을 던진다.
 */
public interface NlpSearchClient {

    SearchResult search(SearchRequest request);

    /**
     * @param allowedDocumentIds 문서 구절 검색 범위. 비어 있으면 구절은 돌아오지 않는다
     * @param examples           의도 점수를 계산할 활성 예시. id 순서로 고정해 보낸다
     */
    record SearchRequest(Long businessId, String question, List<Long> allowedDocumentIds,
                         List<ExampleRef> examples) {

        public SearchRequest {
            allowedDocumentIds = allowedDocumentIds == null
                    ? List.of() : List.copyOf(allowedDocumentIds);
            examples = examples == null ? List.of() : List.copyOf(examples);
        }
    }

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

    record PassageHit(Long documentId, int page, String excerpt, double score,
                      Long indexVersionId, Integer chunkNo) {
        public PassageHit(Long documentId, int page, String excerpt, double score) {
            this(documentId, page, excerpt, score, null, null);
        }
    }

    class NlpSearchException extends RuntimeException {
        public NlpSearchException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
