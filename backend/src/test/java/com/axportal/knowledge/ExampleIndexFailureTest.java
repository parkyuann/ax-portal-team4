package com.axportal.knowledge;

import com.axportal.knowledge.NlpKnowledgeClient.NlpKnowledgeException;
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
 * 예시 등록·수정에서 색인에 실패하면 저장이 되돌아가는지 본다(명세 NLP05).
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
class ExampleIndexFailureTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean NlpKnowledgeClient nlpKnowledgeClient;

    private MockHttpSession admin() throws Exception {
        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"t-admin@example.com","name":"테스트관리자"}""")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) login.getRequest().getSession(false);
    }

    /** 테스트 사이에 데이터가 남으므로 키를 매번 다르게 넣는다. */
    private Long insertIntent() {
        String key = "INT-" + System.nanoTime();
        jdbc.update("""
                INSERT INTO intents (business_id, intent_key, name, target_type,
                                     target_screen_path)
                VALUES ((SELECT id FROM businesses WHERE code = 'TBIZ'), ?, '이름',
                        'SCREEN', '/tasks')""", key);
        return jdbc.queryForObject(
                "SELECT id FROM intents WHERE intent_key = ?", Long.class, key);
    }

    @Test
    @DisplayName("색인에 실패하면 등록은 503이고 예시와 감사 기록이 남지 않는다")
    void 등록_색인_실패는_저장을_되돌린다() throws Exception {
        doThrow(new NlpKnowledgeException("색인 서버에 닿지 못했습니다.", null))
                .when(nlpKnowledgeClient).syncExample(any());
        Long intent = insertIntent();

        mockMvc.perform(post("/api/admin/intents/" + intent + "/examples")
                        .session(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"question":"휴가는 어떻게 쓰나요?"}""")
                        .with(csrf()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("INDEX_UPDATE_FAILED"));

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM intent_examples WHERE intent_id = ?", Long.class, intent))
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action = 'EXAMPLE_CREATE'", Long.class))
                .isZero();
    }

    @Test
    @DisplayName("색인에 실패하면 수정은 503이고 문장과 활성 상태가 그대로다")
    void 수정_색인_실패는_수정을_되돌린다() throws Exception {
        doThrow(new NlpKnowledgeException("색인 서버에 닿지 못했습니다.", null))
                .when(nlpKnowledgeClient).syncExample(any());
        Long intent = insertIntent();
        jdbc.update("""
                INSERT INTO intent_examples (intent_id, question) VALUES (?, '원래 문장')""",
                intent);
        Long example = jdbc.queryForObject(
                "SELECT id FROM intent_examples WHERE intent_id = ?", Long.class, intent);
        int version = jdbc.queryForObject(
                "SELECT version FROM intent_examples WHERE id = ?", Integer.class, example);

        mockMvc.perform(patch("/api/admin/examples/" + example)
                        .session(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"question":"바뀐 문장","active":false,"version":%d}"""
                                .formatted(version))
                        .with(csrf()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("INDEX_UPDATE_FAILED"));

        assertThat(jdbc.queryForObject(
                "SELECT question FROM intent_examples WHERE id = ?", String.class, example))
                .isEqualTo("원래 문장");
        assertThat(jdbc.queryForObject(
                "SELECT active FROM intent_examples WHERE id = ?", Boolean.class, example))
                .isTrue();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action = 'EXAMPLE_UPDATE'", Long.class))
                .isZero();
    }

    @Test
    @DisplayName("예시 준비에 실패하면 등록은 503이고 예시와 감사 기록이 남지 않는다")
    void 등록_준비_실패는_저장을_되돌린다() throws Exception {
        doThrow(new NlpKnowledgeException("준비 서버에 닿지 못했습니다.", null))
                .when(nlpKnowledgeClient).prepareExamples(any(), any());
        Long intent = insertIntent();

        mockMvc.perform(post("/api/admin/intents/" + intent + "/examples")
                        .session(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"question":"휴가는 어떻게 쓰나요?"}""")
                        .with(csrf()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("INDEX_UPDATE_FAILED"));

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM intent_examples WHERE intent_id = ?", Long.class, intent))
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action = 'EXAMPLE_CREATE'", Long.class))
                .isZero();
    }

    @Test
    @DisplayName("예시 준비에 실패하면 수정은 503이고 문장과 활성 상태가 그대로다")
    void 수정_준비_실패는_수정을_되돌린다() throws Exception {
        doThrow(new NlpKnowledgeException("준비 서버에 닿지 못했습니다.", null))
                .when(nlpKnowledgeClient).prepareExamples(any(), any());
        Long intent = insertIntent();
        jdbc.update("""
                INSERT INTO intent_examples (intent_id, question) VALUES (?, '원래 문장')""",
                intent);
        Long example = jdbc.queryForObject(
                "SELECT id FROM intent_examples WHERE intent_id = ?", Long.class, intent);
        int version = jdbc.queryForObject(
                "SELECT version FROM intent_examples WHERE id = ?", Integer.class, example);

        mockMvc.perform(patch("/api/admin/examples/" + example)
                        .session(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"question":"바뀐 문장","active":false,"version":%d}"""
                                .formatted(version))
                        .with(csrf()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("INDEX_UPDATE_FAILED"));

        assertThat(jdbc.queryForObject(
                "SELECT question FROM intent_examples WHERE id = ?", String.class, example))
                .isEqualTo("원래 문장");
        assertThat(jdbc.queryForObject(
                "SELECT active FROM intent_examples WHERE id = ?", Boolean.class, example))
                .isTrue();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action = 'EXAMPLE_UPDATE'", Long.class))
                .isZero();
    }
}