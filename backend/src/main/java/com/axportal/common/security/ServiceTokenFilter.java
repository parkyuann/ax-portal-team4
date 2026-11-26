package com.axportal.common.security;

import com.axportal.common.error.ErrorCode;
import com.axportal.common.error.ErrorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

/**
 * 연동 API(/api/integration/**)의 서비스 토큰 인증과 호출 기록(명세 F25).
 *
 * 두 인증 방식을 경로로 가른다. 연동 API는 Bearer 토큰만, 나머지는 세션만 받는다.
 * 섞어 쓰면 401 WRONG_AUTH_TYPE이다(공통 테스트 P05). CSRF 필터보다 앞에 두어,
 * 토큰으로 완료 API를 부른 요청이 CSRF 403이 아니라 명세대로 401을 받게 한다.
 *
 * 토큰은 SHA-256 해시로만 찾는다. DB에는 해시만 있고 원문은 발급 응답에서 한 번만 나간다.
 * 폐기 여부를 요청마다 DB에서 읽으므로 폐기하면 다음 요청부터 401 TOKEN_REVOKED다(P04).
 * 인증 정보는 이 요청에만 두고 세션에 저장하지 않는다.
 */
@Slf4j
public class ServiceTokenFilter extends OncePerRequestFilter {

    public static final String AUTHORITY = "SERVICE";
    private static final String INTEGRATION_PREFIX = "/api/integration/";
    private static final String BEARER = "Bearer ";
    private static final int MAX_PATH_LENGTH = 500;  // api_call_logs.request_path

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public ServiceTokenFilter(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    private record Client(Long id, boolean revoked, Set<Long> businessIds) {
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        String authorization = request.getHeader("Authorization");
        boolean bearer = authorization != null
                && authorization.regionMatches(true, 0, BEARER, 0, BEARER.length());

        if (!path.startsWith(INTEGRATION_PREFIX)) {
            if (bearer) {
                reject(response, request, ErrorCode.WRONG_AUTH_TYPE);
                return;
            }
            filterChain.doFilter(request, response);
            return;
        }

        if (!bearer) {
            // 세션은 있는데 토큰이 없으면 사람이 연동 API를 부른 것이다(명세 INT01 "사람 세션은 401")
            boolean person = SecurityContextHolder.getContext().getAuthentication() != null
                    && SecurityContextHolder.getContext().getAuthentication().getPrincipal()
                    instanceof UserPrincipal;
            reject(response, request, person ? ErrorCode.WRONG_AUTH_TYPE : ErrorCode.UNAUTHENTICATED);
            return;
        }

        Client client = find(hash(authorization.substring(BEARER.length()).trim()));
        if (client == null) {
            // 없는 토큰은 기록할 대상(api_client_id)이 없어 호출 기록을 남기지 않는다
            reject(response, request, ErrorCode.UNAUTHENTICATED);
            return;
        }
        if (client.revoked()) {
            reject(response, request, ErrorCode.TOKEN_REVOKED);
            record(client.id(), path, HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(
                new ServicePrincipal(client.id(), client.businessIds()), null,
                List.of(new SimpleGrantedAuthority(AUTHORITY))));
        SecurityContextHolder.setContext(context);
        try {
            filterChain.doFilter(request, response);
        } finally {
            record(client.id(), path, response.getStatus());
        }
    }

    /** 발급할 때도 같은 방식으로 해시한다(ApiClientService). */
    public static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private Client find(String tokenHash) {
        return jdbc.query("""
                SELECT c.id, c.revoked_at IS NOT NULL AS revoked,
                       coalesce(array_agg(b.business_id) FILTER (WHERE b.business_id IS NOT NULL),
                                '{}') AS business_ids
                  FROM api_clients c
                  LEFT JOIN api_client_businesses b ON b.api_client_id = c.id
                 WHERE c.token_hash = ?
                 GROUP BY c.id
                """, (rs, row) -> new Client(rs.getLong("id"), rs.getBoolean("revoked"),
                        Arrays.stream((Long[]) rs.getArray("business_ids").getArray())
                                .collect(Collectors.toUnmodifiableSet())),
                tokenHash).stream().findFirst().orElse(null);
    }

    /**
     * 명세 F25 "호출 기록". 경로만 남기고 쿼리 문자열과 토큰은 넣지 않는다.
     *
     * 기록이 실패해도 예외를 밖으로 내보내지 않는다. finally에서 불리는데 응답이 아직
     * 커밋 전이라, 여기서 던지면 정상으로 끝난 요약 조회가 500으로 바뀌기 때문이다.
     * 기록 누락은 warn 로그로 알 수 있게 남긴다.
     */
    private void record(Long clientId, String path, int status) {
        String stored = path.length() > MAX_PATH_LENGTH ? path.substring(0, MAX_PATH_LENGTH) : path;
        try {
            jdbc.update("INSERT INTO api_call_logs (api_client_id, request_path, status_code) VALUES (?, ?, ?)",
                    clientId, stored, status);
            jdbc.update("UPDATE api_clients SET last_used_at = now() WHERE id = ?", clientId);
        } catch (RuntimeException e) {
            log.warn("서비스 토큰 호출 기록 실패: clientId={}, status={}", clientId, status, e);
        }
    }

    /** 필터는 GlobalExceptionHandler 앞이라 오류 본문을 직접 쓴다(RestAuthenticationEntryPoint와 같은 모양). */
    private void reject(HttpServletResponse response, HttpServletRequest request, ErrorCode code)
            throws IOException {
        String requestId = request.getHeader("X-Request-Id");
        response.setStatus(code.getStatus().value());
        response.setContentType("application/json;charset=UTF-8");
        objectMapper.writeValue(response.getWriter(), ErrorResponse.of(code, List.of(),
                requestId != null ? requestId : UUID.randomUUID().toString()));
    }
}
