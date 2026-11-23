package com.axportal.common.error;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * 매핑 없는 API 경로(#119).
 * 아직 백엔드가 없는 API를 화면이 먼저 부르면 500이 아니라 404로 알려야 한다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/lookup-fixture.sql")
@Transactional
class UnmappedPathTest {

    @Autowired MockMvc mockMvc;

    @Test
    void 로그인한_사용자가_없는_경로를_부르면_404다() throws Exception {
        MockHttpSession session = (MockHttpSession) mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"l-admin@example.com","name":"조회관리자"}""")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);

        mockMvc.perform(get("/api/home/does-not-exist").session(session))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
    }

    @Test
    void 로그인하지_않았으면_경로가_없어도_401이다() throws Exception {
        // 보안 필터가 먼저 막는다. 없는 경로라는 사실로 API 구조를 알려 주지 않는다
        mockMvc.perform(get("/api/home/does-not-exist"))
                .andExpect(status().isUnauthorized());
    }
}
