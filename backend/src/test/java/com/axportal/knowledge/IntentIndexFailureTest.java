package com.axportal.knowledge;

import com.axportal.knowledge.NlpKnowledgeClient.NlpKnowledgeException;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 의도 등록과 수정에서 색인에 실패하면 저장이 되돌아가는지 본다.
 *
 * 트랜잭션 안에서는 서비스의 롤백이 롤백 표시만 남기고 데이터는 테스트가 끝날 때까지
 * 보인다. 그래서 트랜잭션 없이 돌리고 픽스처를 클래스 단위로 넣고 지운다.
 * QaIndexFailureTest와 같은 방식이다. 넣기 전에도 비운다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql(statements = "TRUNCATE TABLE businesses, users, audit_logs CASCADE",
        executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
@Sql(scripts = "/permission-fixture.sql",
        executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
@Sql(statements = "TRUNCATE TABLE businesses, users, audit_logs CASCADE",
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_CLASS)
class IntentIndexFailureTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean NlpKnowledgeClient nlpKnowledgeClient;

    @Test
    @DisplayName("색인에 실패하면 503이고 수정과 감사 기록이 남지 않는다")
    void 색인_실패는_수정을_되돌린다() throws Exception {
        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"t-admin@example.com","name":"테스트관리자"}""")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        Long businessId = jdbc.queryForObject(
                "SELECT id FROM businesses WHERE code = 'TBIZ'", Long.class);

        // 등록은 목이 정상일 때 마친다. 실패 설정은 수정 직전에 건다
        MvcResult created = mockMvc.perform(post("/api/admin/intents")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessId":"%d","key":"INT-1","name":"원래 이름",
                                 "targetType":"SCREEN","targetKey":"/tasks"}"""
                                .formatted(businessId))
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andReturn();
        String body = created.getResponse().getContentAsString(StandardCharsets.UTF_8);
        String id = JsonPath.read(body, "$.id");
        int version = JsonPath.read(body, "$.version");

        doThrow(new NlpKnowledgeException("색인 서버에 닿지 못했습니다.", null))
                .when(nlpKnowledgeClient).syncIntent(any());

        mockMvc.perform(patch("/api/admin/intents/" + id)
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"바뀐 이름","version":%d}""".formatted(version))
                        .with(csrf()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("INDEX_UPDATE_FAILED"));

        assertThat(jdbc.queryForObject(
                "SELECT name FROM intents WHERE id = ?", String.class, Long.valueOf(id)))
                .isEqualTo("원래 이름");
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action = 'INTENT_UPDATE'", Long.class))
                .isZero();
    }

    @Test
    @DisplayName("등록에서 색인에 실패하면 503이고 의도와 감사 기록이 남지 않는다")
    void 등록_색인_실패는_등록을_되돌린다() throws Exception {
        doThrow(new NlpKnowledgeException("색인 서버에 닿지 못했습니다.", null))
                .when(nlpKnowledgeClient).syncIntent(any());

        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"t-admin@example.com","name":"테스트관리자"}""")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        Long businessId = jdbc.queryForObject(
                "SELECT id FROM businesses WHERE code = 'TBIZ'", Long.class);
        // 클래스 안의 다른 테스트가 만든 감사 기록과 섞이지 않도록 전후를 비교한다
        Long auditBefore = jdbc.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action = 'INTENT_CREATE'", Long.class);

        mockMvc.perform(post("/api/admin/intents")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessId":"%d","key":"INT-2","name":"등록 실패",
                                 "targetType":"SCREEN","targetKey":"/tasks"}"""
                                .formatted(businessId))
                        .with(csrf()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("INDEX_UPDATE_FAILED"));

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM intents WHERE intent_key = 'INT-2'", Long.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action = 'INTENT_CREATE'", Long.class))
                .isEqualTo(auditBefore);
    }
}