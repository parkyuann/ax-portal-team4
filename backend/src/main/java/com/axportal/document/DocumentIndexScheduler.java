package com.axportal.document;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 색인 요청과 상태 확인을 주기로 돌린다.
 *
 * 등록(DOC04)은 QUEUED로 표시만 하고 NLP를 부르지 않는다. 등록이 색인 서비스에
 * 매이면 NLP가 잠깐 멈출 때 문서를 올릴 수 없다. 요청은 여기서 모아 보낸다.
 *
 * 문서 하나씩 서비스를 부른다. 서비스 쪽이 문서마다 트랜잭션을 열어, 하나가 깨져도
 * 나머지는 진행한다. 여기서 예외를 삼키는 것도 같은 이유다. 한 번 터져서 주기가
 * 멈추면 색인이 통째로 서 버린다.
 *
 * 운영 장비가 한 대라 여러 대가 같은 문서를 집어 가는 경우는 없다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.document.index-poll.enabled",
        havingValue = "true", matchIfMissing = true)
public class DocumentIndexScheduler {

    private final DocumentIndexService documentIndexService;

    @Scheduled(fixedDelayString = "${app.document.index-poll-ms:15000}")
    public void run() {
        for (Long id : documentIndexService.pendingRequestIds()) {
            try {
                documentIndexService.requestOne(id);
            } catch (RuntimeException e) {
                log.warn("색인 요청 중 오류 documentId={}", id, e);
            }
        }
        for (Long id : documentIndexService.runningIds()) {
            try {
                documentIndexService.pollOne(id);
            } catch (RuntimeException e) {
                log.warn("색인 상태 확인 중 오류 documentId={}", id, e);
            }
        }
    }
}