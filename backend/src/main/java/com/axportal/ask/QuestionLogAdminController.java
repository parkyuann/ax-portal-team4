package com.axportal.ask;

import com.axportal.ask.dto.QuestionLogPatchRequest;
import com.axportal.ask.dto.QuestionLogResponse;
import com.axportal.common.dto.PageResponse;
import com.axportal.common.security.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** NLP10~NLP11 질문 기록 관리. 관리자 전용이다. */
@RestController
@RequestMapping("/api/admin/question-logs")
@RequiredArgsConstructor
public class QuestionLogAdminController {

    private final QuestionLogAdminService questionLogAdminService;

    /** NLP10. businessId는 필수다. 최신순이다. */
    @GetMapping
    public PageResponse<QuestionLogResponse> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam String businessId,
            @RequestParam(required = false) String noAnswer,
            @RequestParam(defaultValue = "false") boolean unansweredOnly,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return questionLogAdminService.list(
                principal.userId(), businessId, noAnswer, unansweredOnly, status, page, size);
    }

    /** NLP11. 보내지 않은 resolution과 linkedIntentId는 그대로 둔다. */
    @PatchMapping("/{logId}")
    public QuestionLogResponse update(@AuthenticationPrincipal UserPrincipal principal,
                                      @PathVariable String logId,
                                      @Valid @RequestBody QuestionLogPatchRequest request) {
        return questionLogAdminService.update(principal.userId(), logId, request);
    }
}
