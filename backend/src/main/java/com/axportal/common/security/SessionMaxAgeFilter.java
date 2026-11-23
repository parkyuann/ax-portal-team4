package com.axportal.common.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 로그인 후 최대 세션 시간(#71). 계속 사용해도 이 시간이 지나면 다시 로그인해야 한다.
 *
 * 로그인할 때 기존 세션을 버리고 새로 만들므로(AuthController.authenticate)
 * 세션 생성 시각이 곧 로그인 시각이다. 그래서 시각을 따로 저장하지 않는다.
 *
 * 여기서 401을 직접 쓰지 않고 세션만 폐기한 뒤 넘긴다. 로그인 화면이 쓰는
 * /api/auth/config, /api/auth/login은 만료된 쿠키가 남아 있어도 그대로 동작해야 하고,
 * 나머지 경로는 뒤의 권한 검사가 401로 막는다. 이때 응답 코드(SESSION_EXPIRED)는
 * RestAuthenticationEntryPoint가 "쿠키는 있는데 세션이 없음"으로 판단한다.
 */
public class SessionMaxAgeFilter extends OncePerRequestFilter {

    private final Duration maxAge;
    private final Clock clock;

    public SessionMaxAgeFilter(Duration maxAge) {
        this(maxAge, Clock.systemUTC());
    }

    /** 테스트에서 시각을 옮겨 실제로 기다리지 않고 확인한다. */
    SessionMaxAgeFilter(Duration maxAge, Clock clock) {
        this.maxAge = maxAge;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null && expired(session)) {
            session.invalidate();
            SecurityContextHolder.clearContext();
        }
        filterChain.doFilter(request, response);
    }

    private boolean expired(HttpSession session) {
        Instant loginAt = Instant.ofEpochMilli(session.getCreationTime());
        return clock.instant().isAfter(loginAt.plus(maxAge));
    }
}
