package com.axportal.integration;

import com.axportal.common.audit.AuditLog;
import com.axportal.common.audit.AuditLogRepository;
import com.axportal.common.dto.PageResponse;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.AdminGuard;
import com.axportal.common.security.ServiceTokenFilter;
import java.security.SecureRandom;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * OPS06~08 서비스 토큰 목록·발급·폐기(명세 F25). 관리자 전용이다.
 *
 * 원문 토큰은 발급 응답에서 한 번만 나가고, DB·감사 기록·로그에는 SHA-256 해시도 원문도
 * 쓰지 않는다(해시는 api_clients에만). 폐기는 행을 지우지 않고 revoked_at만 채워
 * 호출 기록(api_call_logs)이 가리키는 대상을 남긴다.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ApiClientService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    /** 접두어로 어떤 비밀인지 알아보게 한다. 로그·채팅에 붙여졌을 때 찾기 쉽다. */
    private static final String TOKEN_PREFIX = "axp_";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate jdbc;
    private final AdminGuard adminGuard;
    private final AuditLogRepository auditLogRepository;

    public record ApiClientResponse(String id, String name, String scope, List<String> businessIds,
                                    String createdBy, OffsetDateTime createdAt,
                                    OffsetDateTime lastUsedAt, OffsetDateTime revokedAt) {
    }

    public record IssuedToken(ApiClientResponse client, String token) {
    }

    private static final String SELECT = """
            SELECT c.id, c.name, c.scope, c.created_by, c.created_at, c.last_used_at, c.revoked_at,
                   coalesce(array_agg(b.business_id ORDER BY b.business_id)
                            FILTER (WHERE b.business_id IS NOT NULL), '{}') AS business_ids
              FROM api_clients c
              LEFT JOIN api_client_businesses b ON b.api_client_id = c.id
            """;

    /** OPS06. 최근 발급순. */
    @Transactional(readOnly = true)
    public PageResponse<ApiClientResponse> list(Long actorId, int page, int size) {
        adminGuard.require(actorId);
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        long total = jdbc.queryForObject("SELECT count(*) FROM api_clients", Long.class);
        List<ApiClientResponse> items = jdbc.query(SELECT + " GROUP BY c.id ORDER BY c.id DESC LIMIT ? OFFSET ?",
                this::toResponse, size, (long) (page - 1) * size);
        return new PageResponse<>(items, page, size, total, (int) ((total + size - 1) / size));
    }

    /** OPS07. 쓰기 scope는 이번 필수 범위가 아니라 READ만 받는다(요청 DTO에서 막는다). */
    public IssuedToken issue(Long actorId, ApiClientWriteRequest request) {
        adminGuard.require(actorId);
        List<Long> businessIds = businessIds(request.businessIds());

        String token = newToken();
        Long id = jdbc.queryForObject("""
                INSERT INTO api_clients (name, token_hash, scope, created_by)
                VALUES (?, ?, ?, ?) RETURNING id
                """, Long.class, request.name().trim(), ServiceTokenFilter.hash(token),
                request.scope(), actorId);
        for (Long businessId : businessIds) {
            jdbc.update("INSERT INTO api_client_businesses (api_client_id, business_id) VALUES (?, ?)",
                    id, businessId);
        }
        // 누가 어떤 이름·사업으로 발급했는지만 남긴다. 토큰과 해시는 넣지 않는다
        auditLogRepository.save(AuditLog.of(null, "API_CLIENT_CREATE", "API_CLIENT", String.valueOf(id), actorId,
                Map.of("name", request.name().trim(), "businessIds",
                        businessIds.stream().map(String::valueOf).collect(Collectors.joining(",")))));
        return new IssuedToken(find(id), token);
    }

    /** OPS08. 이미 폐기한 토큰을 다시 폐기해도 204다(감사 기록은 처음 한 번). */
    public void revoke(Long actorId, String clientId) {
        adminGuard.require(actorId);
        Long id = pathId(clientId);
        List<Boolean> revoked = jdbc.query("SELECT revoked_at IS NOT NULL FROM api_clients WHERE id = ? FOR UPDATE",
                (rs, row) -> rs.getBoolean(1), id);
        if (revoked.isEmpty()) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        if (!revoked.get(0)) {
            jdbc.update("UPDATE api_clients SET revoked_at = now() WHERE id = ?", id);
            auditLogRepository.save(AuditLog.of(null, "API_CLIENT_REVOKE", "API_CLIENT", String.valueOf(id), actorId));
        }
    }

    /** 32바이트(256비트) 난수. URL·헤더에 그대로 쓸 수 있게 base64url로 만든다. */
    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return TOKEN_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** 없는 사업은 422다. 같은 사업을 두 번 보내면 한 번으로 친다. */
    private List<Long> businessIds(List<String> raw) {
        List<Long> ids = List.copyOf(new LinkedHashSet<>(raw.stream().map(this::bodyId).toList()));
        Integer found = jdbc.queryForObject("SELECT count(*) FROM businesses WHERE id = ANY(?)",
                Integer.class, (Object) ids.toArray(Long[]::new));
        if (found == null || found != ids.size()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, List.of(new ApiException.FieldError(
                    "businessIds", "NOT_FOUND", "사업을 찾을 수 없습니다.")));
        }
        return ids;
    }

    private ApiClientResponse find(Long id) {
        return jdbc.queryForObject(SELECT + " WHERE c.id = ? GROUP BY c.id", this::toResponse, id);
    }

    private ApiClientResponse toResponse(ResultSet rs, int row) throws SQLException {
        return new ApiClientResponse(
                rs.getString("id"),
                rs.getString("name"),
                rs.getString("scope"),
                Arrays.stream((Long[]) rs.getArray("business_ids").getArray()).map(String::valueOf).toList(),
                rs.getString("created_by"),
                kst(rs.getObject("created_at", OffsetDateTime.class)),
                kst(rs.getObject("last_used_at", OffsetDateTime.class)),
                kst(rs.getObject("revoked_at", OffsetDateTime.class)));
    }

    /** JDBC는 UTC로 돌려준다. 응답 시각은 KST로 맞춘다(명세 1절). */
    private static OffsetDateTime kst(OffsetDateTime value) {
        return value == null ? null : value.atZoneSameInstant(KST).toOffsetDateTime();
    }

    private Long bodyId(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, List.of(new ApiException.FieldError(
                    "businessIds", "INVALID", "사업 ID 형식이 아닙니다.")));
        }
    }

    private Long pathId(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }
}
