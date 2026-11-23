package com.axportal.home;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.error.ErrorResponse;
import com.axportal.common.idempotency.IdempotencyStore;
import com.axportal.task.TaskCommandService;
import com.axportal.task.dto.TaskResponse;
import com.axportal.task.dto.TaskReviewRequest;
import com.axportal.user.UserRoleRepository;
import com.axportal.user.domain.Role;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

/**
 * HOM04 일괄 확인. 항목마다 TSK06을 그대로 부르고 부분 성공을 허용한다.
 *
 * 이 서비스에는 트랜잭션을 걸지 않는다. TaskCommandService가 호출마다 자기 트랜잭션을
 * 열어서, 한 항목이 실패해도 앞선 항목의 확인은 남는다. 여기에 트랜잭션을 걸면 한
 * 항목의 실패가 전체를 되돌린다. 멱등 저장소가 문장마다 바로 커밋되는 것도 같은 전제다.
 *
 * 항목별 권한·상태·version은 TSK06이 판정한다. 이미 확인된 건은 ALREADY_REVIEWED로
 * 실패 처리되고 기록이 늘지 않는다. 요청 전체는 리더나 관리자 역할이 하나도 없을 때만
 * 403이다. 사업별 권한은 할 일마다 갈리므로 항목 오류로 나간다.
 *
 * 같은 키·본문을 다시 보내면 최초 응답을 돌려준다. 응답을 한 번 직렬화한 JSON으로
 * 저장해 두고 그대로 내보내서, 객체로 다시 읽다가 모양이 어긋나지 않는다. 저장 열이
 * jsonb라 공백과 키 순서는 처음과 다를 수 있고 내용은 같다.
 * 예상하지 못한 예외로 중간에 멈추면 "처리 중" 행을 치우고 500으로 둔다. 같은 키로
 * 다시 보내면 이미 확인된 항목은 ALREADY_REVIEWED로 나온다.
 */
@Service
@RequiredArgsConstructor
public class BulkReviewService {

    static final String PATH = "/api/tasks/reviews/bulk";
    private static final int MAX_KEY_LENGTH = 128;
    private static final MediaType JSON_UTF8 = MediaType.parseMediaType("application/json;charset=UTF-8");

    private final TaskCommandService taskCommandService;
    private final UserRoleRepository userRoleRepository;
    private final IdempotencyStore idempotencyStore;
    private final ObjectMapper objectMapper;

    public ResponseEntity<String> review(Long actorId, String idempotencyKey,
                                         String requestId, BulkReviewRequest request) {
        if (!hasReviewRole(actorId)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        String key = requireKey(idempotencyKey);
        requireDistinct(request);

        IdempotencyStore.Begin begin = idempotencyStore.begin(
                actorId, PATH, key, requestHash(request));
        if (begin.replay()) {
            return json(begin.status(), begin.body());
        }

        try {
            String id = requestId != null ? requestId : UUID.randomUUID().toString();
            List<BulkReviewResponse.Result> results = new ArrayList<>(request.items().size());
            for (BulkReviewRequest.Item item : request.items()) {
                results.add(reviewOne(actorId, item, id));
            }
            String body = objectMapper.writeValueAsString(new BulkReviewResponse(results));
            idempotencyStore.complete(actorId, PATH, key, 200, body);
            return json(200, body);
        } catch (RuntimeException e) {
            idempotencyStore.abandon(actorId, PATH, key);
            throw e;
        }
    }

    private BulkReviewResponse.Result reviewOne(Long actorId, BulkReviewRequest.Item item,
                                                String requestId) {
        try {
            TaskResponse task = taskCommandService.review(
                    actorId, item.taskId(), new TaskReviewRequest(item.version()));
            return new BulkReviewResponse.Result(item.taskId(), true, task, null);
        } catch (ApiException e) {
            return failure(item, e.getErrorCode(), e.getFields(), requestId);
        } catch (ObjectOptimisticLockingFailureException e) {
            // 같은 순간에 다른 요청이 그 할 일을 바꿨다
            return failure(item, ErrorCode.VERSION_CONFLICT, List.of(), requestId);
        }
    }

    private BulkReviewResponse.Result failure(BulkReviewRequest.Item item, ErrorCode code,
                                              List<ApiException.FieldError> fields,
                                              String requestId) {
        return new BulkReviewResponse.Result(item.taskId(), false, null,
                ErrorResponse.of(code, fields, requestId).error());
    }

    /** 리더나 관리자 역할이 어느 사업에든 하나라도 있는지. 사업별 판정은 항목마다 TSK06이 한다. */
    private boolean hasReviewRole(Long actorId) {
        return userRoleRepository.findByUserId(actorId).stream()
                .anyMatch(role -> role.getRole() == Role.LEADER || role.getRole() == Role.ADMIN);
    }

    private String requireKey(String idempotencyKey) {
        String key = idempotencyKey == null ? "" : idempotencyKey.trim();
        if (key.isEmpty()) {
            throw invalidKey("REQUIRED", "Idempotency-Key 헤더가 필요합니다.");
        }
        if (key.length() > MAX_KEY_LENGTH) {
            throw invalidKey("TOO_LONG", "Idempotency-Key는 128자 이하여야 합니다.");
        }
        return key;
    }

    private ApiException invalidKey(String code, String message) {
        return new ApiException(ErrorCode.VALIDATION_ERROR,
                List.of(new ApiException.FieldError("Idempotency-Key", code, message)));
    }

    /** 같은 할 일을 두 번 넣으면 두 번째가 항상 실패하므로 처음부터 막는다. */
    private void requireDistinct(BulkReviewRequest request) {
        Set<String> seen = new HashSet<>();
        List<BulkReviewRequest.Item> items = request.items();
        for (int i = 0; i < items.size(); i++) {
            if (!seen.add(items.get(i).taskId().trim())) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                        new ApiException.FieldError("items[" + i + "].taskId", "DUPLICATE",
                                "같은 할 일이 두 번 들어 있습니다.")));
            }
        }
    }

    /** 요청 본문의 해시. 항목의 순서까지 같아야 같은 본문으로 본다. */
    static String requestHash(BulkReviewRequest request) {
        StringBuilder canonical = new StringBuilder();
        for (BulkReviewRequest.Item item : request.items()) {
            canonical.append(item.taskId().trim()).append(':').append(item.version()).append('\n');
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ResponseEntity<String> json(int status, String body) {
        return ResponseEntity.status(status).contentType(JSON_UTF8).body(body);
    }
}