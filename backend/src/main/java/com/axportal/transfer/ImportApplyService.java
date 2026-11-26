package com.axportal.transfer;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.idempotency.IdempotencyStore;
import com.axportal.common.security.AdminGuard;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

/**
 * IMP03 적용의 멱등 처리. HOM04(BulkReviewService)와 같은 구조다.
 *
 * 이 서비스에는 트랜잭션을 걸지 않는다. 멱등 저장소가 문장마다 바로 커밋돼야 "처리 중" 행이
 * 일을 시작하기 전에 다른 요청에게 보인다. 실제 변경은 CourseImportApplier가 자기 트랜잭션에서
 * 한다. 실패하면 "처리 중" 행을 치워 같은 키로 다시 시도할 수 있게 한다.
 *
 * 같은 키와 본문을 다시 보내면 처음 응답을 그대로 돌려준다. 다른 본문이면 409다.
 */
@Service
@RequiredArgsConstructor
public class ImportApplyService {

    private static final int MAX_KEY_LENGTH = 128;
    private static final MediaType JSON_UTF8 = MediaType.parseMediaType("application/json;charset=UTF-8");

    private final AdminGuard adminGuard;
    private final CourseImportApplier applier;
    private final SettingsImportApplier settingsApplier;
    private final ImportJobRepository jobRepository;
    private final IdempotencyStore idempotencyStore;
    private final ObjectMapper objectMapper;

    public ResponseEntity<String> apply(Long actorId, String jobId, String idempotencyKey,
                                        ImportApplyRequest request) {
        adminGuard.require(actorId);
        String key = requireKey(idempotencyKey);
        Long id = ImportService.parseId(jobId);
        String path = "/api/admin/imports/" + id + "/apply";

        ImportKind kind = jobRepository.findById(id)
                .filter(job -> job.getCreatedBy().equals(actorId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND))
                .getKind();
        if (kind == ImportKind.COURSES && !request.keepKeys().isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                    new ApiException.FieldError("keepKeys", "NOT_APPLICABLE",
                            "과정 가져오기는 keepKeys를 지원하지 않습니다.")));
        }

        IdempotencyStore.Begin begin = idempotencyStore.begin(
                actorId, path, key, requestHash(id, request));
        if (begin.replay()) {
            return json(begin.status(), begin.body());
        }

        try {
            ImportDtos.JobResponse result = kind == ImportKind.COURSES
                    ? applier.apply(actorId, id, request.skipErrorRows(), request.previewRevision())
                    : settingsApplier.apply(actorId, id, request);
            String body = objectMapper.writeValueAsString(result);
            idempotencyStore.complete(actorId, path, key, 200, body);
            return json(200, body);
        } catch (RuntimeException e) {
            idempotencyStore.abandon(actorId, path, key);
            throw e;
        }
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

    private static String requestHash(Long jobId, ImportApplyRequest request) {
        return CourseImportPlanner.sha256(jobId + "|" + request.skipErrorRows() + "|"
                + request.previewRevision() + "|" + request.keepKeys().stream().sorted().toList());
    }

    private static ResponseEntity<String> json(int status, String body) {
        return ResponseEntity.status(status).contentType(JSON_UTF8).body(body);
    }
}
