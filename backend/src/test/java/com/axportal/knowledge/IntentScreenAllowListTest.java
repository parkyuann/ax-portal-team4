package com.axportal.knowledge;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 화면 허용 경로 설정(app.knowledge.screen-paths)을 켠 상태의 NLP02.
 *
 * 설정이 비어 있을 때의 동작(형식만 검사)은 IntentAdminTest가 본다.
 */
@SpringBootTest(properties = {
        "app.auth.mode=demo",
        "app.knowledge.screen-paths=/tasks, /documents"
})
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class IntentScreenAllowListTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean NlpKnowledgeClient nlpKnowledgeClient;

    private MockHttpSession admin() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"t-admin@example.com","name":"테스트관리자"}""")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private ResultActions postScreen(MockHttpSession session, String key, String path)
            throws Exception {
        Long businessId = jdbc.queryForObject(
                "SELECT id FROM businesses WHERE code = 'TBIZ'", Long.class);
        return mockMvc.perform(post("/api/admin/intents")
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"businessId":"%d","key":"%s","name":"이름",
                         "targetType":"SCREEN","targetKey":"%s"}"""
                        .formatted(businessId, key, path))
                .with(csrf()));
    }

    @Test
    @DisplayName("허용 목록에 있는 경로만 등록된다. 목록의 공백은 무시한다")
    void 허용_목록을_따른다() throws Exception {
        MockHttpSession session = admin();

        postScreen(session, "INT-1", "/tasks").andExpect(status().isCreated());
        postScreen(session, "INT-2", "/documents").andExpect(status().isCreated());
        postScreen(session, "INT-3", "/admin/users")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("targetKey"))
                .andExpect(jsonPath("$.error.fields[0].code").value("NOT_ALLOWED"));
        // 목록에 있는 경로의 하위 경로도 따로 허용하지 않는다
        postScreen(session, "INT-4", "/tasks/today")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("NOT_ALLOWED"));
    }
}