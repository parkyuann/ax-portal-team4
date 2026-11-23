package com.axportal.task.dto;

import java.util.List;

/** TSK03 응답. 할 일 하나와 지우지 않고 쌓인 이력. */
public record TaskDetailResponse(TaskResponse task, List<CompletionLogResponse> logs) {
}