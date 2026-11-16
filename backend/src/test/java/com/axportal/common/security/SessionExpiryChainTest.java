package com.axportal.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

/**
 * #71 만료된 세션 쿠키가 실제 보안 필터 체인을 지날 때의 응답.
 * SessionExpiryTest가 부품을 따로 보고, 여기서는 필터 등록과 permitAll·진입점과의 조합을 본다.
 *
 * 최대 시간을 1ms로 줄여, 로그인한 세션이 다음 요청에서 바로 만료되게 한다.
 * 나머지 테스트는 로그인하지 않으므로 이 값의 영향을 받지 않는다.
 */
@SpringBootTest(properties = {"app.auth.mode=demo", "app.session.max-age=1ms"})
@AutoConfigureMockMvc
class SessionExpiryChainTest {

    @Autowired MockMvc mockMvc;

    /** 브라우저가 이미 사라진 세션의 쿠키를 보내는 상황 */
    private static final RequestPostProcessor STALE_COOKIE = request -> {
        request.setRequestedSessionId("expired-session");
        request.setRequestedSessionIdValid(false);
        return request;
    };

    @Test
    @DisplayName("만료된 세션 쿠키로 보호된 API를 부르면 401 SESSION_EXPIRED다")
    void 보호된_API는_SESSION_EXPIRED다() throws Exception {
        mockMvc.perform(get("/api/me").with(STALE_COOKIE))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("SESSION_EXPIRED"));
    }

    @Test
    @DisplayName("만료된 세션 쿠키가 남아 있어도 로그인 화면용 설정 조회는 된다")
    void 로그인_화면은_막히지_않는다() throws Exception {
        mockMvc.perform(get("/api/auth/config").with(STALE_COOKIE))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("쿠키 없이 보호된 API를 부르면 401 UNAUTHENTICATED다")
    void 쿠키가_없으면_UNAUTHENTICATED다() throws Exception {
        mockMvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
    }

    @Test
    @Transactional
    @Sql("/permission-fixture.sql")
    @DisplayName("로그인 후 최대 시간이 지나면 필터가 세션을 폐기하고 다음 요청은 401이다")
    void 최대_시간이_지나면_필터가_세션을_폐기한다() throws Exception {
        MockHttpSession session = (MockHttpSession) mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"t-admin@example.com","name":"테스트관리자"}""")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);

        // 최대 시간(1ms)을 확실히 넘긴다
        Thread.sleep(5);

        // SecurityConfig에서 필터 등록이 빠지면 여기서 200이 나와 실패한다.
        // MockMvc는 세션 무효화 후에도 isRequestedSessionIdValid가 바뀌지 않아
        // 응답 코드(SESSION_EXPIRED)는 진입점 테스트에서 따로 본다
        mockMvc.perform(get("/api/me").session(session))
                .andExpect(status().isUnauthorized());
        assertThat(session.isInvalid()).isTrue();
    }
}
