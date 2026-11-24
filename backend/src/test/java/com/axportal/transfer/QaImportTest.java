package com.axportal.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.axportal.knowledge.QaItemRepository;
import com.axportal.knowledge.domain.QaItem;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/** IMP06 설정 가져오기 중 qa. 픽스처의 사업 코드는 TBIZ다. */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class QaImportTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired QaItemRepository qaItemRepository;

    private void reload() {
        em.flush();
        em.clear();
    }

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

    private Long businessId() {
        return jdbc.queryForObject("SELECT id FROM businesses WHERE code = 'TBIZ'", Long.class);
    }

    private void insertQa(String key, String question, String answer, boolean active) {
        qaItemRepository.saveAndFlush(
                QaItem.create(businessId(), key, question, answer, null, null, active));
    }

    private QaItem find(String key) {
        return qaItemRepository.findByBusinessIdAndQaKey(businessId(), key).orElse(null);
    }

    private static String bundle(String... records) {
        return "{\"formatVersion\":1,\"kind\":\"qa\",\"exportedAt\":\"2026-11-24T00:00:00Z\","
                + "\"records\":[" + String.join(",", records) + "]}";
    }

    private static String qa(String businessCode, String key, String question, String answer,
                             String active) {
        StringBuilder out = new StringBuilder("{");
        if (businessCode != null) {
            out.append("\"businessCode\":\"").append(businessCode).append("\",");
        }
        out.append("\"key\":\"").append(key).append("\",\"question\":\"").append(question).append("\",");
        if (answer != null) {
            out.append("\"answer\":\"").append(answer).append("\",");
        }
        if (active != null) {
            out.append("\"active\":").append(active).append(",");
        }
        out.setLength(out.length() - 1);
        return out.append("}").toString();
    }

    private String previewOk(String json) throws Exception {
        var request = multipart("/api/admin/import")
                .file(new MockMultipartFile("file", "qa.json", "application/json",
                        json.getBytes(StandardCharsets.UTF_8)))
                .param("kind", "qa").param("dryRun", "true")
                .session(loginAsAdmin()).with(csrf());
        return mockMvc.perform(request).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private ResultActions apply(String body, String key, String keepKeys) throws Exception {
        return mockMvc.perform(post("/api/admin/imports/{id}/apply", (String) JsonPath.read(body, "$.id"))
                .session(loginAsAdmin()).with(csrf())
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"skipErrorRows":false,"previewRevision":"%s","keepKeys":%s}"""
                        .formatted((String) JsonPath.read(body, "$.previewRevision"), keepKeys)));
    }

    private int count(String sql) {
        Integer value = jdbc.queryForObject(sql, Integer.class);
        return value == null ? 0 : value;
    }

    @Test
    @DisplayName("Q&A 미리보기는 추가·변경·그대로·오류를 가르고 키는 대문자로 맞춰 비교한다")
    void 미리보기는_행을_가르고_데이터를_바꾸지_않는다() throws Exception {
        insertQa("QA-SAME", "질문 같음", "답 같음", true);
        insertQa("QA-CHG", "옛 질문", "옛 답", true);

        String body = previewOk(bundle(
                qa("TBIZ", "NEW-1", "새 질문", "새 답", "true"),
                qa("TBIZ", "QA-SAME", "질문 같음", "답 같음", "true"),
                qa("TBIZ", "qa-chg", "새 질문", "새 답", "true"),
                qa("NOPE", "X-1", "질문", "답", "true"),
                qa("TBIZ", "NO-ANSWER", "질문", null, "true"),
                qa("TBIZ", "DUP-1", "질문", "답", "true"),
                qa("TBIZ", "DUP-1", "질문", "답", "true")));

        assertThat((String) JsonPath.read(body, "$.kind")).isEqualTo("QA");
        assertThat((Integer) JsonPath.read(body, "$.counts.added")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(body, "$.counts.changed")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(body, "$.counts.unchanged")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(body, "$.counts.error")).isEqualTo(4);

        mockMvc.perform(get("/api/admin/imports/{id}?size=100", (String) JsonPath.read(body, "$.id"))
                        .session(loginAsAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.items[0].status").value("ADD"))
                .andExpect(jsonPath("$.rows.items[0].key").value("TBIZ/NEW-1"))
                .andExpect(jsonPath("$.rows.items[1].status").value("UNCHANGED"))
                .andExpect(jsonPath("$.rows.items[2].status").value("CHANGE"))
                .andExpect(jsonPath("$.rows.items[2].key").value("TBIZ/QA-CHG"))
                .andExpect(jsonPath("$.rows.items[2].changes[0].field").value("question"))
                .andExpect(jsonPath("$.rows.items[2].changes[0].before").value("옛 질문"))
                .andExpect(jsonPath("$.rows.items[2].changes[1].field").value("answer"))
                .andExpect(jsonPath("$.rows.items[3].errors[0].code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.rows.items[4].errors[0].code").value("REQUIRED"))
                .andExpect(jsonPath("$.rows.items[5].errors[0].code").value("DUPLICATE"))
                .andExpect(jsonPath("$.rows.items[6].errors[0].code").value("DUPLICATE"));

        reload();
        assertThat(find("NEW-1")).isNull();
        assertThat(find("QA-CHG").getQuestion()).isEqualTo("옛 질문");
    }

    @Test
    @DisplayName("적용하면 Q&A를 만들고 고치며 감사 기록이 남는다")
    void 적용하면_QA를_만들고_고친다() throws Exception {
        insertQa("QA-CHG", "옛 질문", "옛 답", true);
        String body = previewOk(bundle(
                qa("TBIZ", "NEW-1", "새 질문", "새 답", "true"),
                qa("TBIZ", "QA-CHG", "새 질문", "새 답", "false")));

        apply(body, "key-1", "[]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPLIED"));
        reload();

        assertThat(find("NEW-1").getQuestion()).isEqualTo("새 질문");
        assertThat(find("NEW-1").isActive()).isTrue();
        QaItem changed = find("QA-CHG");
        assertThat(changed.getQuestion()).isEqualTo("새 질문");
        assertThat(changed.getAnswer()).isEqualTo("새 답");
        assertThat(changed.isActive()).isFalse();
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'QA_CREATE'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'QA_UPDATE'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'IMPORT_APPLY'")).isEqualTo(1);
    }

    @Test
    @DisplayName("keepKeys로 고른 Q&A 변경은 적용하지 않는다")
    void keepKeys로_고른_변경은_유지된다() throws Exception {
        insertQa("QA-1", "옛 질문 1", "옛 답 1", true);
        insertQa("QA-2", "옛 질문 2", "옛 답 2", true);
        String body = previewOk(bundle(
                qa("TBIZ", "QA-1", "새 질문 1", "새 답 1", "true"),
                qa("TBIZ", "QA-2", "새 질문 2", "새 답 2", "true")));

        apply(body, "key-1", "[\"TBIZ/QA-1\"]").andExpect(status().isOk());
        reload();

        assertThat(find("QA-1").getQuestion()).isEqualTo("옛 질문 1");
        assertThat(find("QA-2").getQuestion()).isEqualTo("새 질문 2");
    }

    @Test
    @DisplayName("미리보기 뒤에 같은 키의 Q&A가 먼저 생기면 PREVIEW_STALE 409다")
    void 미리보기_뒤에_바뀌면_409다() throws Exception {
        String body = previewOk(bundle(qa("TBIZ", "NEW-1", "새 질문", "새 답", "true")));
        insertQa("NEW-1", "끼어든 질문", "끼어든 답", true);

        apply(body, "key-1", "[]")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PREVIEW_STALE"));
        assertThat(find("NEW-1").getQuestion()).isEqualTo("끼어든 질문");
    }
}
