package com.axportal.knowledge;

import com.axportal.ask.ActiveExampleRepository;
import com.axportal.ask.ExampleRef;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.knowledge.NlpKnowledgeClient.ExampleIndexEntry;
import com.axportal.knowledge.NlpKnowledgeClient.NlpKnowledgeException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 사업의 활성 예시 전체를 NLP에 준비시킨다.
 *
 * NLP의 예시 준비 호출은 바뀐 것만이 아니라 전체 목록을 받는다. 그래서 예시가 바뀌거나
 * 의도가 켜지고 꺼질 때마다 그 사업의 현재 활성 예시를 다시 조회해 보낸다.
 * 부르는 쪽 저장 트랜잭션 안에서 불러야 한다. 방금 저장한 변경이 조회에 보이고,
 * 실패하면 저장도 함께 되돌아간다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class ExampleIndexPreparer {

    private final ActiveExampleRepository activeExampleRepository;
    private final NlpKnowledgeClient nlpKnowledgeClient;

    /** 실패하면 503(INDEX_UPDATE_FAILED)으로 올려 저장을 되돌린다. */
    void prepare(Long businessId) {
        List<ExampleRef> active = activeExampleRepository.findActive(businessId);
        List<ExampleIndexEntry> entries = active.stream()
                .map(e -> new ExampleIndexEntry(
                        e.id(), e.intentId(), businessId, e.question(), true))
                .toList();
        try {
            nlpKnowledgeClient.prepareExamples(businessId, entries);
        } catch (NlpKnowledgeException e) {
            log.warn("예시 준비에 실패했습니다. businessId={}, count={}", businessId, entries.size(), e);
            throw new ApiException(ErrorCode.INDEX_UPDATE_FAILED);
        }
    }
}
