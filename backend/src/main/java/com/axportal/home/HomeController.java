package com.axportal.home;

import com.axportal.common.dto.PageResponse;
import com.axportal.common.security.UserPrincipal;
import com.axportal.task.dto.CompletionLogResponse;
import jakarta.validation.Valid;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 홈·처리 기록 묶음(HOM01~04). */
@RestController
@RequiredArgsConstructor
public class HomeController {

    private final CompletionLogQueryService completionLogQueryService;
    private final AssigneeHomeService assigneeHomeService;
    private final LeaderHomeService leaderHomeService;
    private final BulkReviewService bulkReviewService;

    /** HOM01. 내 할 일의 마감 상태별 건수와 과정별 진행. 할 일 목록은 TSK01이 준다. */
    @GetMapping("/api/home/assignee")
    public AssigneeHomeResponse assignee(@AuthenticationPrincipal UserPrincipal principal,
                                         @RequestParam String businessId) {
        return assigneeHomeService.get(principal.userId(), businessId);
    }

    /** HOM02. 리더 이상이 자기 범위의 건수·과정 진행·주별 지연 추이를 본다. */
    @GetMapping("/api/home/leader")
    public LeaderHomeResponse leader(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam String businessId,
            @RequestParam(required = false) String orgUnitId,
            @RequestParam(required = false) String areaId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate to) {
        return leaderHomeService.get(principal.userId(), businessId, orgUnitId, areaId, from, to);
    }

    /** HOM03. 리더 이상이 자기 범위의 처리 기록을 최신 순으로 본다. */
    @GetMapping("/api/completion-logs")
    public PageResponse<CompletionLogResponse> completionLogs(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam String businessId,
            @RequestParam(required = false) String courseId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String reviewState,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return completionLogQueryService.list(principal.userId(), businessId, courseId,
                action, reviewState, from, to, page, size);
    }

    /**
     * HOM04. 여러 할 일을 한 번에 확인한다. 항목별로 성공·실패가 갈린다.
     * 같은 Idempotency-Key와 본문을 다시 보내면 처음 응답을 그대로 돌려준다.
     */
    @PostMapping("/api/tasks/reviews/bulk")
    public ResponseEntity<String> bulkReview(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestHeader(value = "X-Request-Id", required = false) String requestId,
            @Valid @RequestBody BulkReviewRequest request) {
        return bulkReviewService.review(principal.userId(), idempotencyKey, requestId, request);
    }
}