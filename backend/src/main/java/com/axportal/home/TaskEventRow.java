package com.axportal.home;

import com.axportal.task.domain.CompletionLog;
import java.time.OffsetDateTime;

/** 주별 추이에서 그 시점의 완료 여부를 되짚는 데 쓰는 완료·완료 취소 기록 한 건. */
public record TaskEventRow(Long taskId, CompletionLog.Action action, OffsetDateTime createdAt) {
}