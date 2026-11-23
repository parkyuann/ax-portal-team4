package com.axportal.task;

import com.axportal.task.domain.CompletionLog;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 한 할 일의 이력에서 reviewedAt을 계산한다(명세 15절).
 *
 * reviewedAt은 저장 컬럼이 아니라 이력을 훑어 만드는 값이다. COMPLETE 이벤트에만 붙고,
 * 그 완료 뒤에 온 REVIEW의 시각이다. 그 사이에 완료 취소(CANCEL)가 있었으면 없다.
 * 확인만 취소(REVIEW_CANCEL)해도 없다.
 *
 * 할 일 상세(TSK03)와 처리 기록 피드(HOM03)가 같은 규칙을 쓰도록 한 곳에 둔다.
 */
public final class CompletionHistory {

    private CompletionHistory() {
    }

    /**
     * @param logsOfOneTask 한 할 일의 이력. 오래된 것부터 정렬돼 있어야 한다
     * @return 이력 id별 reviewedAt. 확인 시각이 없는 이력은 키가 없다
     */
    public static Map<Long, OffsetDateTime> reviewedAtByLogId(List<CompletionLog> logsOfOneTask) {
        Map<Long, OffsetDateTime> reviewedAt = new HashMap<>();
        Long lastComplete = null;
        for (CompletionLog log : logsOfOneTask) {
            switch (log.getAction()) {
                case COMPLETE -> lastComplete = log.getId();
                case REVIEW -> {
                    if (lastComplete != null) {
                        reviewedAt.put(lastComplete, log.getCreatedAt());
                    }
                }
                case CANCEL -> {
                    if (lastComplete != null) {
                        reviewedAt.remove(lastComplete);
                    }
                    lastComplete = null;
                }
                case REVIEW_CANCEL -> {
                    if (lastComplete != null) {
                        reviewedAt.remove(lastComplete);
                    }
                }
                case NOTE -> {
                    // 완료 회차와 무관한 기록이다
                }
            }
        }
        return reviewedAt;
    }
}