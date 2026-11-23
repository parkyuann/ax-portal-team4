package com.axportal.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.json.JsonMapper;

/**
 * #71 세션 만료. 실제로 기다리지 않고 시계를 옮겨 확인한다.
 *
 * 필터는 세션을 지우기만 하고, 401 코드는 진입점이 정한다.
 * 둘 다 서블릿 객체만 쓰므로 Spring 컨텍스트 없이 본다.
 */
class SessionExpiryTest {

    private static final Duration MAX_AGE = Duration.ofHours(12);

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    /** 세션 생성(=로그인) 시각에서 elapsed만큼 지난 시계로 필터를 돌린다. */
    private MockHttpServletRequest runFilter(Duration elapsed) throws Exception {
        MockHttpSession session = new MockHttpSession();
        Instant loginAt = Instant.ofEpochMilli(session.getCreationTime());
        Clock clock = Clock.fixed(loginAt.plus(elapsed), ZoneOffset.UTC);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("user", null, List.of()));

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/me");
        request.setSession(session);
        MockFilterChain chain = new MockFilterChain();
        new SessionMaxAgeFilter(MAX_AGE, clock).doFilter(request, new MockHttpServletResponse(), chain);

        // 만료 여부와 상관없이 요청은 뒤로 넘어가야 한다. 로그인 화면 경로가 막히면 안 된다
        assertThat(chain.getRequest()).isSameAs(request);
        return request;
    }

    @Test
    @DisplayName("로그인 후 12시간이 되기 전에는 세션과 인증을 그대로 둔다")
    void 최대_시간_전에는_유지한다() throws Exception {
        MockHttpServletRequest request = runFilter(MAX_AGE.minusMinutes(1));

        assertThat(((MockHttpSession) request.getSession(false)).isInvalid()).isFalse();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
    }

    @Test
    @DisplayName("로그인 후 12시간이 지나면 계속 사용 중이어도 세션을 지우고 인증을 비운다")
    void 최대_시간이_지나면_세션을_지운다() throws Exception {
        MockHttpServletRequest request = runFilter(MAX_AGE.plusSeconds(1));

        assertThat(request.getSession(false)).isNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    @DisplayName("세션이 없는 요청은 건드리지 않는다")
    void 세션이_없으면_그대로_넘긴다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/config");
        MockFilterChain chain = new MockFilterChain();

        new SessionMaxAgeFilter(MAX_AGE, Clock.systemUTC())
                .doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isSameAs(request);
        assertThat(request.getSession(false)).isNull();
    }

    private String commence(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        new RestAuthenticationEntryPoint(JsonMapper.builder().build())
                .commence(request, response, new InsufficientAuthenticationException("no session"));
        assertThat(response.getStatus()).isEqualTo(401);
        return response.getContentAsString();
    }

    @Test
    @DisplayName("세션 쿠키를 보냈는데 세션이 없으면 SESSION_EXPIRED다")
    void 만료된_세션_쿠키는_SESSION_EXPIRED다() throws Exception {
        // 유휴 4시간·최대 12시간·백엔드 재시작 모두 "쿠키는 있는데 세션이 없음"으로 온다
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/me");
        request.setRequestedSessionId("old-session");
        request.setRequestedSessionIdValid(false);

        assertThat(commence(request)).contains("\"SESSION_EXPIRED\"");
    }

    @Test
    @DisplayName("세션 쿠키 없이 오면 UNAUTHENTICATED다")
    void 쿠키가_없으면_UNAUTHENTICATED다() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/me");

        assertThat(commence(request)).contains("\"UNAUTHENTICATED\"");
    }
}
