package com.axportal.ask;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 항상 결과 없음을 돌려주는 임시 구현.
 *
 * NLP의 검색 경로와 응답 형식이 정해지지 않아 호출하지 않는다. 이 상태에서는 모든 질문이
 * NO_ANSWER가 된다. 질문 원문은 로그에 남기지 않는다. 경로가 정해지면 실제 구현으로
 * 바꾸고 이 클래스를 지운다.
 */
@Slf4j
@Component
public class NoResultNlpSearchClient implements NlpSearchClient {

    @Override
    public SearchResult search(Long businessId, String question) {
        log.warn("물어보기 검색을 건너뜁니다. businessId={}", businessId);
        return SearchResult.empty();
    }
}