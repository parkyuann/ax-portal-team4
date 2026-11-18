package com.axportal.knowledge;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 색인을 건너뛰는 임시 구현.
 *
 * NLP의 색인 경로와 형식이 정해지지 않아 호출하지 않고 번호만 로그에 남긴다.
 * 이 상태에서는 Q&A와 의도, 예시를 저장해도 검색에 반영되지 않는다. 경로가 정해지면 실제 구현으로
 * 바꾸고 이 클래스를 지운다.
 */
@Slf4j
@Component
public class SkippingNlpKnowledgeClient implements NlpKnowledgeClient {

    @Override
    public void syncQa(QaIndexEntry entry) {
        log.warn("Q&A 색인을 건너뜁니다. id={}, active={}", entry.id(), entry.active());
    }

    @Override
    public void syncExample(ExampleIndexEntry entry) {
        log.warn("예시 색인을 건너뜁니다. id={}, active={}", entry.id(), entry.active());
    }

    @Override
    public void syncIntent(IntentIndexEntry entry) {
        log.warn("의도 색인을 건너뜁니다. id={}, active={}", entry.id(), entry.active());
    }
}