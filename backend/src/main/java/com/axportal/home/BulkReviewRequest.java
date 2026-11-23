package com.axportal.home;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** HOM04 일괄 확인. 항목은 TSK06의 요청 본문과 같은 {version}에 할 일 id를 더한 것이다. */
public record BulkReviewRequest(
        @NotNull @Size(min = 1, max = 100) List<@NotNull @Valid Item> items) {

    public record Item(@NotBlank String taskId, @NotNull Integer version) {
    }
}