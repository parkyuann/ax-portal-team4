package com.axportal.common.idempotency;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 만료된 Idempotency-Key 행을 하루에 한 번 지운다.
 * 같은 키가 다시 들어올 때만 지워지면 다시 쓰지 않는 키가 계속 쌓인다.
 * 공휴일 갱신(04:00)과 겹치지 않게 04:30에 돌고, 시각은 app.idempotency.cleanup-cron으로
 * 바꿀 수 있다. 서비스 시작 때도 한 번 돌려, 장비가 꺼져 있어 놓친 실행을 메운다.
 * 실패하면 로그를 남기고 다음 실행에서 다시 시도한다.
 */
@Component
@RequiredArgsConstructor
public class IdempotencyCleanupScheduler {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyCleanupScheduler.class);

    private final IdempotencyStore store;

    @EventListener(ApplicationReadyEvent.class)
    @Scheduled(cron = "${app.idempotency.cleanup-cron:0 30 4 * * *}", zone = "Asia/Seoul")
    public void cleanup() {
        try {
            int deleted = store.deleteExpired();
            log.info("만료된 멱등성 키 정리 deleted={}", deleted);
        } catch (RuntimeException e) {
            // 서비스 시작 때도 도는 메서드라 정리 실패가 기동을 막으면 안 된다
            log.warn("만료된 멱등성 키 정리 실패: {}", e.getMessage());
        }
    }
}
