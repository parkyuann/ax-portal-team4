package com.axportal.home;

import com.axportal.common.error.ErrorResponse;
import com.axportal.task.dto.TaskResponse;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** HOM04 응답. 항목마다 성공이면 task, 실패면 error가 채워지고 나머지는 null이다. */
public record BulkReviewResponse(List<Result> results) {

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Result(String taskId, boolean success, TaskResponse task,
                         ErrorResponse.Detail error) {
    }
}