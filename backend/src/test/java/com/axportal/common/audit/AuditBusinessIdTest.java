package com.axportal.common.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/** 이슈 #98. 감사 로그의 사업 id와 새 행의 version 초기값. */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class AuditBusinessIdTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired AuditLogRepository auditLogRepository;

    private MockHttpSession loginAsAdmin() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"t-admin@example.com","name":"테스트관리자"}""")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private Long businessId(String code) {
        return jdbc.queryForObject("SELECT id FROM businesses WHERE code = ?", Long.class, code);
    }

    private Long areaId(String code) {
        return jdbc.queryForObject("SELECT id FROM areas WHERE code = ?", Long.class, code);
    }

    @Test
    @DisplayName("템플릿을 만들면 감사 로그에 그 사업이 남고 version은 1로 저장된다")
    void 템플릿_생성은_사업과_version_1을_남긴다() throws Exception {
        String request = """
                {"businessId":"%d","key":"AUD-T1","name":"감사 확인 템플릿","stage":"등록",
                 "areaId":"%d","tags":["세금"],"base":"START","offset":3,
                 "performer":"교육팀"}"""
                .formatted(businessId("TBIZ"), areaId("TAREA1"));
        MvcResult result = mockMvc.perform(post("/api/admin/templates")
                        .session(loginAsAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request)
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        String id = JsonPath.read(body, "$.id");
        int version = JsonPath.read(body, "$.version");

        assertThat(version).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT version FROM task_templates WHERE id = ?", Integer.class, Long.valueOf(id)))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT business_id FROM audit_logs WHERE action = 'TEMPLATE_CREATE' AND target_id = ?",
                Long.class, id))
                .isEqualTo(businessId("TBIZ"));
    }

    @Test
    @DisplayName("사업 id를 null로 넘기면 null로, 값을 넘기면 그 값으로 저장된다")
    void 사업_없는_기록은_null이다() {
        Long biz = businessId("TBIZ");
        auditLogRepository.save(AuditLog.of(null, "AUD_NULL", "TEST", "1", null));
        auditLogRepository.save(AuditLog.of(biz, "AUD_BIZ", "TEST", "1", null));

        assertThat(jdbc.queryForObject(
                "SELECT business_id FROM audit_logs WHERE action = 'AUD_NULL'", Long.class))
                .isNull();
        assertThat(jdbc.queryForObject(
                "SELECT business_id FROM audit_logs WHERE action = 'AUD_BIZ'", Long.class))
                .isEqualTo(biz);
    }
}
