package com.axportal.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.axportal.knowledge.IntentExampleRepository;
import com.axportal.knowledge.IntentRepository;
import com.axportal.knowledge.QaItemRepository;
import com.axportal.knowledge.domain.Intent;
import com.axportal.knowledge.domain.IntentExample;
import com.axportal.knowledge.domain.IntentTargetType;
import com.axportal.knowledge.domain.QaItem;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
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

/** IMP06 설정 가져오기 중 intents. 픽스처의 사업 코드는 TBIZ이고, 대상 Q&A는 QA-1이다. */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class IntentImportTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired IntentRepository intentRepository;
    @Autowired IntentExampleRepository exampleRepository;
    @Autowired QaItemRepository qaItemRepository;

    private Long qaId;

    @BeforeEach
    void qa를_만든다() {
        qaId = qaItemRepository.saveAndFlush(
                QaItem.create(businessId(), "QA-1", "질문", "답", null, null, true)).getId();
    }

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

    private Long insertIntent(String code, String name, boolean active, String... examples) {
        Long id = intentRepository.saveAndFlush(Intent.create(businessId(), code, name,
                IntentTargetType.QA, qaId, null, null, active)).getId();
        for (String question : examples) {
            exampleRepository.saveAndFlush(IntentExample.create(id, question));
        }
        return id;
    }

    private Intent intentOf(String code) {
        return intentRepository.findByBusinessIdOrderByIdAsc(businessId()).stream()
                .filter(i -> i.getIntentKey().equals(code)).findFirst().orElse(null);
    }

    private List<IntentExample> examplesOf(String code) {
        return exampleRepository.findByIntentIdInOrderByIdAsc(List.of(intentOf(code).getId()));
    }

    private static String bundle(String... records) {
        return "{\"formatVersion\":1,\"kind\":\"intents\",\"exportedAt\":\"2026-11-24T00:00:00Z\","
                + "\"records\":[" + String.join(",", records) + "]}";
    }

    /** targetFields는 "\"targetQaKey\":\"QA-1\"" 같은 조각이고 비어 있으면 대상 없이 보낸다. */
    private static String intent(String businessCode, String code, String name, String targetType,
                                 String targetFields, String active, String examples) {
        StringBuilder out = new StringBuilder("{");
        out.append("\"businessCode\":\"").append(businessCode).append("\",");
        out.append("\"code\":\"").append(code).append("\",");
        out.append("\"name\":\"").append(name).append("\",");
        out.append("\"targetType\":\"").append(targetType).append("\",");
        if (!targetFields.isEmpty()) {
            out.append(targetFields).append(",");
        }
        if (active != null) {
            out.append("\"active\":").append(active).append(",");
        }
        out.append("\"examples\":").append(examples).append("}");
        return out.toString();
    }

    private static String qa(String code, String name, String active, String examples) {
        return intent("TBIZ", code, name, "QA", "\"targetQaKey\":\"QA-1\"", active, examples);
    }

    private static String ex(String question, boolean active) {
        return "{\"question\":\"" + question + "\",\"active\":" + active + "}";
    }

    private static String list(String... items) {
        return "[" + String.join(",", items) + "]";
    }

    private String previewOk(String json) throws Exception {
        var request = multipart("/api/admin/import")
                .file(new MockMultipartFile("file", "intents.json", "application/json",
                        json.getBytes(StandardCharsets.UTF_8)))
                .param("kind", "intents").param("dryRun", "true")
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
                        {"skipErrorRows":true,"previewRevision":"%s","keepKeys":%s}"""
                        .formatted((String) JsonPath.read(body, "$.previewRevision"), keepKeys)));
    }

    private int count(String sql) {
        Integer value = jdbc.queryForObject(sql, Integer.class);
        return value == null ? 0 : value;
    }

    @Test
    @DisplayName("의도 미리보기는 추가·변경·그대로·오류를 가르고 코드는 대문자로 맞춰 비교한다")
    void 미리보기는_행을_가르고_데이터를_바꾸지_않는다() throws Exception {
        insertIntent("IN-SAME", "같음", true, "예시1");
        insertIntent("IN-CHG", "옛 이름", true);

        String body = previewOk(bundle(
                qa("NEW-1", "새 의도", "true", list(ex("예시A", true), ex("예시B", false))),
                qa("IN-SAME", "같음", "true", list(ex("예시1", true))),
                qa("in-chg", "새 이름", "true", list(ex("추가 예시", true))),
                intent("TBIZ", "BAD-QA", "x", "QA", "\"targetQaKey\":\"NOPE\"", "true", "[]"),
                intent("TBIZ", "BAD-DOC", "x", "DOC", "", "true", "[]"),
                intent("TBIZ", "BAD-PATH", "x", "SCREEN",
                        "\"targetScreenPath\":\"javascript:alert(1)\"", "true", "[]"),
                qa("DUP-1", "중복", "true", "[]"),
                qa("DUP-1", "중복", "true", "[]")));

        assertThat((String) JsonPath.read(body, "$.kind")).isEqualTo("INTENTS");
        assertThat((Integer) JsonPath.read(body, "$.counts.added")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(body, "$.counts.changed")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(body, "$.counts.unchanged")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(body, "$.counts.error")).isEqualTo(5);

        mockMvc.perform(get("/api/admin/imports/{id}?size=100", (String) JsonPath.read(body, "$.id"))
                        .session(loginAsAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.items[0].status").value("ADD"))
                .andExpect(jsonPath("$.rows.items[0].key").value("TBIZ/NEW-1"))
                .andExpect(jsonPath("$.rows.items[1].status").value("UNCHANGED"))
                .andExpect(jsonPath("$.rows.items[2].status").value("CHANGE"))
                .andExpect(jsonPath("$.rows.items[2].key").value("TBIZ/IN-CHG"))
                .andExpect(jsonPath("$.rows.items[2].changes[0].field").value("name"))
                .andExpect(jsonPath("$.rows.items[2].changes[1].field").value("examples"))
                .andExpect(jsonPath("$.rows.items[3].errors[0].code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.rows.items[4].errors[0].field").value("targetDocumentSha256"))
                .andExpect(jsonPath("$.rows.items[4].errors[0].code").value("REQUIRED"))
                .andExpect(jsonPath("$.rows.items[5].errors[0].code").value("INVALID"))
                .andExpect(jsonPath("$.rows.items[6].errors[0].code").value("DUPLICATE"))
                .andExpect(jsonPath("$.rows.items[7].errors[0].code").value("DUPLICATE"));

        reload();
        assertThat(intentOf("NEW-1")).isNull();
        assertThat(intentOf("IN-CHG").getName()).isEqualTo("옛 이름");
    }

    @Test
    @DisplayName("적용하면 의도와 예시를 만들고 고치며 감사 기록이 남는다")
    void 적용하면_의도와_예시를_만들고_고친다() throws Exception {
        insertIntent("IN-CHG", "옛 이름", true);
        String body = previewOk(bundle(
                qa("NEW-1", "새 의도", "true", list(ex("예시A", true), ex("예시B", false))),
                qa("IN-CHG", "새 이름", "true", list(ex("추가 예시", true)))));

        apply(body, "key-1", "[]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPLIED"));
        reload();

        Intent created = intentOf("NEW-1");
        assertThat(created.getName()).isEqualTo("새 의도");
        assertThat(created.isActive()).isTrue();
        assertThat(created.getTargetQaId()).isEqualTo(qaId);
        List<IntentExample> examples = examplesOf("NEW-1");
        assertThat(examples).hasSize(2);
        assertThat(examples.get(0).getQuestion()).isEqualTo("예시A");
        assertThat(examples.get(0).isActive()).isTrue();
        assertThat(examples.get(1).getQuestion()).isEqualTo("예시B");
        assertThat(examples.get(1).isActive()).isFalse();

        assertThat(intentOf("IN-CHG").getName()).isEqualTo("새 이름");
        assertThat(examplesOf("IN-CHG")).hasSize(1);

        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'INTENT_CREATE'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'INTENT_UPDATE'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'EXAMPLE_CREATE'")).isEqualTo(3);
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'IMPORT_APPLY'")).isEqualTo(1);
    }

    @Test
    @DisplayName("비활성으로 추가하는 의도도 예시를 붙인 뒤 꺼진다")
    void 비활성_의도도_예시를_붙인_뒤_꺼진다() throws Exception {
        String body = previewOk(bundle(qa("NEW-2", "꺼진 의도", "false", list(ex("예시A", true)))));

        apply(body, "key-1", "[]").andExpect(status().isOk());
        reload();

        assertThat(intentOf("NEW-2").isActive()).isFalse();
        assertThat(examplesOf("NEW-2")).hasSize(1);
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'INTENT_UPDATE'")).isEqualTo(1);
    }

    @Test
    @DisplayName("이미 꺼진 의도에 새 예시를 붙이면서 계속 꺼 두는 변경은 오류 행이다")
    void 꺼진_의도에는_새_예시를_붙일_수_없다() throws Exception {
        insertIntent("IN-OFF", "꺼진 의도", false);
        String body = previewOk(bundle(qa("IN-OFF", "꺼진 의도", "false", list(ex("신규", true)))));

        assertThat((Integer) JsonPath.read(body, "$.counts.error")).isEqualTo(1);
        mockMvc.perform(get("/api/admin/imports/{id}", (String) JsonPath.read(body, "$.id"))
                        .session(loginAsAdmin()))
                .andExpect(jsonPath("$.rows.items[0].errors[0].code").value("INTENT_INACTIVE"));
    }

    @Test
    @DisplayName("keepKeys로 고른 의도 변경은 적용하지 않는다")
    void keepKeys로_고른_변경은_유지된다() throws Exception {
        insertIntent("IN-1", "옛 이름 1", true);
        insertIntent("IN-2", "옛 이름 2", true);
        String body = previewOk(bundle(
                qa("IN-1", "새 이름 1", "true", "[]"), qa("IN-2", "새 이름 2", "true", "[]")));

        apply(body, "key-1", "[\"TBIZ/IN-1\"]").andExpect(status().isOk());
        reload();

        assertThat(intentOf("IN-1").getName()).isEqualTo("옛 이름 1");
        assertThat(intentOf("IN-2").getName()).isEqualTo("새 이름 2");
    }
}
