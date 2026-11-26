package com.axportal.common.idempotency;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Idempotency-Key로 요청 결과를 보존한다(명세 1절). 일괄 확인(HOM04)이 쓰고, 가져오기
 * 적용도 같은 표(idempotency_keys)를 쓴다.
 *
 * 사용자+경로+키가 유일 키다. 처음 오면 응답이 비어 있는 행을 먼저 넣어 "처리 중"으로
 * 두고, 끝나면 응답을 채운다. 같은 키가 또 오면 이렇게 가른다.
 *   - 요청 해시가 다르다  409 IDEMPOTENCY_KEY_REUSED
 *   - 응답이 채워져 있다  처음 응답을 그대로 돌려준다(replay)
 *   - 응답이 비어 있다    409 REQUEST_IN_PROGRESS
 * 만료된 행은 없던 것으로 보고 새로 시작한다. 처리 중인 채로 오래 남은 행은 서버가
 * 중간에 죽은 것으로 보고 이어받는다. 그대로 두면 그 키가 24시간 막힌다.
 *
 * 이 클래스는 트랜잭션을 열지 않는다. 호출하는 쪽이 트랜잭션 밖이면 문장마다 바로
 * 커밋되어, "처리 중" 행이 일을 시작하기 전에 다른 요청에게 보인다. 그 전제로 쓴다.
 */
@Component
@RequiredArgsConstructor
public class IdempotencyStore {

    /** 결과 보존 기간(명세 1절, 잠정). */
    private static final Duration RETENTION = Duration.ofHours(24);

    /** 처리 중으로 이만큼 남아 있으면 중단된 것으로 본다. */
    private static final Duration STALE_AFTER = Duration.ofMinutes(5);

    private final JdbcTemplate jdbc;
    private final Clock clock;

    /**
     * @param replay true면 처음 응답을 돌려준다. status와 body가 그 값이다
     */
    public record Begin(boolean replay, int status, String body) {

        static Begin started() {
            return new Begin(false, 0, null);
        }

        static Begin replayOf(int status, String body) {
            return new Begin(true, status, body);
        }
    }

    private record Row(long id, String requestHash, Integer status, String body,
                       Instant createdAt, Instant expiresAt) {
    }

    /** 처리를 시작해도 되면 started, 이미 끝난 요청이면 replay를 돌려준다. */
    public Begin begin(Long userId, String path, String key, String requestHash) {
        // 동시에 같은 키가 들어와 먼저 넣은 쪽이 있으면 다시 읽어서 가른다
        for (int attempt = 0; attempt < 3; attempt++) {
            Row row = find(userId, path, key);
            Instant now = Instant.now(clock);
            if (row == null) {
                if (insert(userId, path, key, requestHash, now)) {
                    return Begin.started();
                }
                continue;
            }
            if (!row.expiresAt().isAfter(now)) {
                delete(row.id());
                continue;
            }
            if (!row.requestHash().equals(requestHash)) {
                throw new ApiException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
            }
            if (row.body() != null) {
                return Begin.replayOf(row.status() == null ? 200 : row.status(), row.body());
            }
            if (row.createdAt().isBefore(now.minus(STALE_AFTER))) {
                delete(row.id());
                continue;
            }
            throw new ApiException(ErrorCode.REQUEST_IN_PROGRESS);
        }
        throw new ApiException(ErrorCode.REQUEST_IN_PROGRESS);
    }

    /** 처리가 끝났다. 같은 키로 다시 오면 이 응답을 돌려준다. */
    public void complete(Long userId, String path, String key, int status, String body) {
        jdbc.update("""
                UPDATE idempotency_keys
                   SET response_status = ?, response_body = ?::jsonb
                 WHERE user_id = ? AND request_path = ? AND idempotency_key = ?
                """, status, body, userId, path, key);
    }

    /** 처리하다 실패했다. 같은 키로 다시 시도할 수 있게 "처리 중" 행을 치운다. */
    public void abandon(Long userId, String path, String key) {
        jdbc.update("""
                DELETE FROM idempotency_keys
                 WHERE user_id = ? AND request_path = ? AND idempotency_key = ?
                   AND response_body IS NULL
                """, userId, path, key);
    }

    /**
     * 만료된 행을 모두 지우고 지운 건수를 돌려준다. 같은 키가 다시 오지 않으면 begin이 지울
     * 기회가 없어 행이 쌓이기 때문에 정리 작업이 호출한다.
     * 만료 판정은 begin과 같다(expires_at이 지금 이하). 처리 중 행도 만료되면 begin이 없는
     * 행으로 보므로 함께 지운다. 만료 전의 행은 처리 중이든 끝났든 건드리지 않는다.
     */
    public int deleteExpired() {
        return jdbc.update("DELETE FROM idempotency_keys WHERE expires_at <= ?",
                Timestamp.from(Instant.now(clock)));
    }

    private Row find(Long userId, String path, String key) {
        List<Row> rows = jdbc.query("""
                SELECT id, request_hash, response_status, response_body::text,
                       created_at, expires_at
                  FROM idempotency_keys
                 WHERE user_id = ? AND request_path = ? AND idempotency_key = ?
                """,
                (rs, index) -> new Row(
                        rs.getLong("id"),
                        rs.getString("request_hash"),
                        (Integer) rs.getObject("response_status"),
                        rs.getString(4),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getTimestamp("expires_at").toInstant()),
                userId, path, key);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private boolean insert(Long userId, String path, String key, String requestHash,
                           Instant now) {
        try {
            jdbc.update("""
                    INSERT INTO idempotency_keys
                        (user_id, request_path, idempotency_key, request_hash,
                         created_at, expires_at)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """,
                    userId, path, key, requestHash,
                    Timestamp.from(now), Timestamp.from(now.plus(RETENTION)));
            return true;
        } catch (DataIntegrityViolationException e) {
            // 같은 키를 다른 요청이 먼저 넣었다
            return false;
        }
    }

    private void delete(long id) {
        jdbc.update("DELETE FROM idempotency_keys WHERE id = ?", id);
    }
}