package com.axportal.task;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.idempotency.IdempotencyStore;
import com.axportal.task.dto.TaskResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * TSK04 완료, TSK05 완료 취소, TSK06 리더 확인에 Idempotency-Key를 붙인다(명세 1절).
 *
 * 이 클래스에는 트랜잭션을 걸지 않는다. TaskCommandService가 호출마다 자기 트랜잭션을
 * 열고, 멱등 저장소는 문장마다 바로 커밋되어야 "처리 중" 행이 일을 시작하기 전에 다른
 * 요청에게 보인다. 일괄 확인(HOM04)과 같은 전제다.
 *
 * 키는 선택이다. 없으면 지금처럼 바로 처리한다. 있으면 같은 키와 본문의 재시도에
 * 처음 응답을 그대로 돌려준다. 같은 키에 다른 본문이면 409 IDEMPOTENCY_KEY_REUSED,
 * 아직 처리 중이면 409 REQUEST_IN_PROGRESS다(IdempotencyStore가 가른다).
 *
 * 실패한 요청은 저장하지 않는다. 예외가 나면 "처리 중" 행을 치워 같은 키로 다시 보낼 수
 * 있게 한다. 성공한 응답만 24시간 보존한다. 응답은 한 번 직렬화한 JSON 그대로 저장하고
 * 내보낸다. 저장 열이 jsonb라 공백과 키 순서는 처음과 다를 수 있고 내용은 같다.
 */
@Component
@RequiredArgsConstructor
public class IdempotentTaskCommand {

    private static final int MAX_KEY_LENGTH = 128;
    private static final MediaType JSON_UTF8 = MediaType.parseMediaType("application/json;charset=UTF-8");

    private final IdempotencyStore idempotencyStore;
    private final ObjectMapper objectMapper;

    /**
     * @param path             저장 범위를 가르는 요청 경로. 할 일 id와 동작이 들어 있다
     * @param canonicalRequest 요청 본문을 같은 값끼리 같은 문자열로 접은 것. 해시를 만든다
     * @param action           실제 처리. 키가 없으면 바로, 있으면 처음 한 번만 부른다
     */
    public ResponseEntity<?> run(Long actorId, String path, String idempotencyKey,
                                 String canonicalRequest, Supplier<TaskResponse> action) {
        String key = normalize(idempotencyKey);
        if (key == null) {
            return ResponseEntity.ok(action.get());
        }

        IdempotencyStore.Begin begin = idempotencyStore.begin(
                actorId, path, key, hash(canonicalRequest));
        if (begin.replay()) {
            return json(begin.status(), begin.body());
        }

        try {
            String body = objectMapper.writeValueAsString(action.get());
            idempotencyStore.complete(actorId, path, key, 200, body);
            return json(200, body);
        } catch (RuntimeException e) {
            idempotencyStore.abandon(actorId, path, key);
            throw e;
        }
    }

    /** 비었으면 키가 없는 것으로 본다. 128자를 넘으면 422다(HOM04와 같은 규칙). */
    private String normalize(String idempotencyKey) {
        String key = idempotencyKey == null ? "" : idempotencyKey.trim();
        if (key.isEmpty()) {
            return null;
        }
        if (key.length() > MAX_KEY_LENGTH) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                    new ApiException.FieldError("Idempotency-Key", "TOO_LONG",
                            "Idempotency-Key는 128자 이하여야 합니다.")));
        }
        return key;
    }

    private static String hash(String canonicalRequest) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonicalRequest.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ResponseEntity<String> json(int status, String body) {
        return ResponseEntity.status(status).contentType(JSON_UTF8).body(body);
    }
}
