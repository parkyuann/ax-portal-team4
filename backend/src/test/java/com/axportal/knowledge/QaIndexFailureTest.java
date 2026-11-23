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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 색인에 실패하면 저장이 되돌아가는지 본다.
 *
 * 테스트가 트랜잭션 안이면 서비스의 롤백이 롤백 표시만 남기고 데이터는 테스트가 끝날
 * 때까지 보인다. 그래서 트랜잭션 없이 돌리고 픽스처를 클래스 단위로 넣고 지운다.
 * 동시성 테스트와 같은 방식이다.
 *
 * 넣기 전에도 비운다. 앞서 돌린 테스트가 중간에 죽어 픽스처가 남아 있으면 같은 행을
 * 다시 넣다가 클래스 초기화부터 실패한다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql(statements = "TRUNCATE TABLE businesses, users, audit_logs CASCADE",
        executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
@Sql(scripts = "/permission-fixture.sql",
        executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
@Sql(statements = "TRUNCATE TABLE businesses, users, audit_logs CASCADE",
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_CLASS)
class QaIndexFailureTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean NlpKnowledgeClient nlpKnowledgeClient;

    @Test
    @DisplayName("색인에 실패하면 503이고 저장과 감사 기록이 남지 않는다")
    void 색인_실패는_저장을_되돌린다() throws Exception {
        doThrow(new NlpKnowledgeException("색인 서버에 닿지 못했습니다.", null))
                .when(nlpKnowledgeClient).syncQa(any());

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

        mockMvc.perform(post("/api/admin/qa")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessId":"%d","key":"FAQ-1","question":"질문","answer":"답"}"""
                                .formatted(businessId))
                        .with(csrf()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("INDEX_UPDATE_FAILED"));

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM qa_items", Long.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action = 'QA_CREATE'", Long.class)).isZero();
    }
}