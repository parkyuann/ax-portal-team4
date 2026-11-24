package com.axportal.common.idempotency;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;

/** 만료된 Idempotency-Key 행 정리. 시각은 고정한 Clock으로 정한다. */
@SpringBootTest(properties = "app.auth.mode=demo")
@Sql("/permission-fixture.sql")
@Transactional
class IdempotencyCleanupTest {

    private static final Instant NOW = Instant.parse("2026-06-01T00:00:00Z");
    private static final String PATH = "/api/test";

    @Autowired JdbcTemplate jdbc;

    private IdempotencyStore store() {
        return new IdempotencyStore(jdbc, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private Long userId() {
        return jdbc.queryForObject(
                "SELECT id FROM users WHERE email = 't-admin@example.com'", Long.class);
    }

    /** done가 false면 응답이 비어 있는 처리 중 행이다. */
    private void insertKey(Long userId, String key, boolean done, Instant expiresAt) {
        jdbc.update("""
                INSERT INTO idempotency_keys
                    (user_id, request_path, idempotency_key, request_hash,
                     response_status, response_body, created_at, expires_at)
                VALUES (?, ?, ?, 'hash', ?, ?::jsonb, ?, ?)
                """,
                userId, PATH, key,
                done ? 200 : null, done ? "{}" : null,
                Timestamp.from(expiresAt.minus(Duration.ofHours(24))),
                Timestamp.from(expiresAt));
    }

    private Set<String> keys() {
        return new HashSet<>(jdbc.queryForList(
                "SELECT idempotency_key FROM idempotency_keys", String.class));
    }

    @Test
    @DisplayName("만료 시각이 지났거나 같은 행만 지우고, 처리 중 행도 만료되면 지운다")
    void 만료된_행만_지운다() {
        // 다른 테스트가 남긴 행과 섞이지 않게 비운다. 테스트가 끝나면 롤백된다
        jdbc.update("DELETE FROM idempotency_keys");
        Long user = userId();
        insertKey(user, "done-expired", true, NOW.minusSeconds(1));
        insertKey(user, "done-at-expiry", true, NOW);
        insertKey(user, "running-expired", false, NOW.minusSeconds(1));
        insertKey(user, "done-alive", true, NOW.plusSeconds(1));
        insertKey(user, "running-alive", false, NOW.plusSeconds(1));

        int deleted = store().deleteExpired();

        assertEquals(3, deleted);
        assertEquals(Set.of("done-alive", "running-alive"), keys());
    }

    @Test
    @DisplayName("지울 행이 없으면 0을 돌려준다")
    void 지울_행이_없으면_영이다() {
        jdbc.update("DELETE FROM idempotency_keys");
        insertKey(userId(), "alive", true, NOW.plusSeconds(60));

        assertEquals(0, store().deleteExpired());
        assertEquals(Set.of("alive"), keys());
    }
}
