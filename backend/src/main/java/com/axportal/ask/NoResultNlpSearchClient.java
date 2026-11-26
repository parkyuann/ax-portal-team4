package com.axportal.ask;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 항상 결과 없음을 돌려주는 임시 구현.
 *
 * app.ask.nlp.enabled가 꺼져 있을 때만 쓰인다(기본값). 이 상태에서는 NLP를 부르지 않고
 * 모든 질문이 NO_ANSWER가 된다. 질문 원문은 로그에 남기지 않는다. NLP 검색이 준비돼
 * 설정을 켜면 HttpNlpSearchClient가 대신하고 이 클래스는 지운다.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.ask.nlp.enabled", havingValue = "false", matchIfMissing = true)
public class NoResultNlpSearchClient implements NlpSearchClient {

    @Override
    public SearchResult search(SearchRequest request) {
        log.warn("물어보기 검색을 건너뜁니다. businessId={}", request.businessId());
        return SearchResult.empty();
    }
}