package com.axportal.knowledge;

import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 색인을 건너뛰는 구현.
 *
 * app.ask.nlp.enabled가 꺼져 있거나 없으면 쓰인다. 이 상태에서는 NLP를 호출하지 않고
 * 번호만 로그에 남기므로, Q&A와 의도, 예시를 저장해도 NLP 준비가 일어나지 않는다.
 * 켜져 있으면 HttpNlpKnowledgeClient가 대신 등록된다.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.ask.nlp.enabled", havingValue = "false", matchIfMissing = true)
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

    @Override
    public void prepareExamples(Long businessId, List<ExampleIndexEntry> examples) {
        log.warn("예시 준비를 건너뜁니다. businessId={}, count={}", businessId, examples.size());
    }
}