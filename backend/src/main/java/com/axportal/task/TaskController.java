package com.axportal.task;

import com.axportal.common.dto.PageResponse;
import com.axportal.common.security.UserPrincipal;
import com.axportal.task.dto.TaskCancelRequest;
import com.axportal.task.dto.TaskCompleteRequest;
import com.axportal.task.dto.TaskDetailResponse;
import com.axportal.task.dto.TaskResponse;
import com.axportal.task.dto.TaskReviewRequest;
import jakarta.validation.Valid;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * TSK01 내 할 일, TSK02 과정별 할 일, TSK03 상세.
 *
 * 경로가 둘로 갈린다. 내 할 일과 상세는 /api/tasks 아래이고, 과정별 목록은
 * 명세대로 /api/courses/{courseId}/tasks다.
 */
@RestController
@RequiredArgsConstructor
public class TaskController {

    private final TaskQueryService taskQueryService;
    private final TaskCommandService taskCommandService;
    private final IdempotentTaskCommand idempotentTaskCommand;

    /** TSK01. 웹과 앱이 함께 쓴다. */
    @GetMapping("/api/tasks/my")
    public PageResponse<TaskResponse> listMine(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam String businessId,
            @RequestParam(required = false) String courseId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String deadlineState,
            @RequestParam(required = false) String scope,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return taskQueryService.listMine(principal.userId(), businessId, courseId, status,
                deadlineState, scope, q, from, to, page, size);
    }

    /** TSK02. 과정을 볼 수 있는지 먼저 검사한다. */
    @GetMapping("/api/courses/{courseId}/tasks")
    public PageResponse<TaskResponse> listByCourse(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String courseId,
            @RequestParam(required = false) String areaId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return taskQueryService.listByCourse(principal.userId(), courseId, areaId,
                status, q, page, size);
    }

    /** TSK03. 지우지 않고 쌓인 이력과 원래 날짜·당김 사유를 함께 돌려준다. */
    @GetMapping("/api/tasks/{taskId}")
    public TaskDetailResponse get(@AuthenticationPrincipal UserPrincipal principal,
                                  @PathVariable String taskId) {
        return taskQueryService.get(principal.userId(), taskId);
    }

    /**
     * TSK04 완료. 그 할 일의 담당자만 한다.
     *
     * Idempotency-Key를 보내면 같은 키와 본문의 재시도에 처음 응답을 돌려준다. 키가 없으면
     * 지금처럼 바로 처리한다. 동시 처리는 version으로 막는다.
     */
    @PostMapping("/api/tasks/{taskId}/complete")
    public ResponseEntity<?> complete(@AuthenticationPrincipal UserPrincipal principal,
                                      @PathVariable String taskId,
                                      @RequestHeader(value = "Idempotency-Key", required = false)
                                      String idempotencyKey,
                                      @Valid @RequestBody TaskCompleteRequest request) {
        return idempotentTaskCommand.run(principal.userId(),
                "/api/tasks/" + taskId.trim() + "/complete", idempotencyKey,
                request.version() + ":" + memoOf(request.memo()),
                () -> taskCommandService.complete(principal.userId(), taskId, request));
    }

    /** TSK05 완료 취소. 사유를 적어야 하고 리더 확인도 함께 풀린다. */
    @PostMapping("/api/tasks/{taskId}/cancel")
    public ResponseEntity<?> cancel(@AuthenticationPrincipal UserPrincipal principal,
                                    @PathVariable String taskId,
                                    @RequestHeader(value = "Idempotency-Key", required = false)
                                    String idempotencyKey,
                                    @Valid @RequestBody TaskCancelRequest request) {
        return idempotentTaskCommand.run(principal.userId(),
                "/api/tasks/" + taskId.trim() + "/cancel", idempotencyKey,
                request.version() + ":" + memoOf(request.memo()),
                () -> taskCommandService.cancel(principal.userId(), taskId, request));
    }

    /** TSK06 리더 확인. 완료됐고 확인이 필요한 할 일만 받는다. */
    @PostMapping("/api/tasks/{taskId}/review")
    public ResponseEntity<?> review(@AuthenticationPrincipal UserPrincipal principal,
                                    @PathVariable String taskId,
                                    @RequestHeader(value = "Idempotency-Key", required = false)
                                    String idempotencyKey,
                                    @Valid @RequestBody TaskReviewRequest request) {
        return idempotentTaskCommand.run(principal.userId(),
                "/api/tasks/" + taskId.trim() + "/review", idempotencyKey,
                String.valueOf(request.version()),
                () -> taskCommandService.review(principal.userId(), taskId, request));
    }

    /** 본문이 같은지 가를 때 앞뒤 공백 차이는 같은 메모로 본다. */
    private static String memoOf(String memo) {
        return memo == null ? "" : memo.trim();
    }
}