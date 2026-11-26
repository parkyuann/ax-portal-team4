package com.axportal.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.axportal.template.TaskTemplateRepository;
import com.axportal.template.domain.TaskTemplate;
import com.axportal.template.domain.TemplateBase;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.util.List;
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

/** IMP06 설정 가져오기 중 templates. 픽스처의 사업 코드는 TBIZ, 영역은 TAREA1·TAREA2다. */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class TemplateImportTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired TaskTemplateRepository templateRepository;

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

    private Long areaId(String code) {
        return jdbc.queryForObject("SELECT id FROM areas WHERE code = ?", Long.class, code);
    }

    private Long insertInactiveArea() {
        jdbc.update("INSERT INTO areas (business_id, code, name, display_order, active, "
                + "allow_cross_area_read) VALUES (?, 'TOFF', '비활성 영역', 99, false, false)",
                businessId());
        return areaId("TOFF");
    }

    private void insertTemplate(String key, String name, Long areaId, TemplateBase base,
                                int offset, Integer offsetLong, Integer offsetShort) {
        templateRepository.saveAndFlush(TaskTemplate.create(businessId(), key, name, "1단계",
                areaId, List.of(), base, offset, offsetLong, offsetShort, null, null, null,
                false, true));
    }

    private TaskTemplate find(String key) {
        return templateRepository.findByBusinessIdOrderByStageAscIdAsc(businessId()).stream()
                .filter(t -> t.getTemplateKey().equals(key)).findFirst().orElse(null);
    }

    private static String bundle(String... records) {
        return "{\"formatVersion\":1,\"kind\":\"templates\",\"exportedAt\":\"2026-11-24T00:00:00Z\","
                + "\"records\":[" + String.join(",", records) + "]}";
    }

    /** extra는 ,"offsetLong":null 처럼 앞에 쉼표를 붙인 조각이다. */
    private static String tpl(String businessCode, String key, String name, String areaCode,
                              String base, String offset, String extra) {
        return "{\"businessCode\":\"" + businessCode + "\",\"key\":\"" + key + "\",\"name\":\""
                + name + "\",\"stage\":\"1단계\",\"areaCode\":\"" + areaCode + "\",\"base\":\""
                + base + "\",\"offset\":" + offset + (extra == null ? "" : extra) + "}";
    }

    private String previewOk(String json) throws Exception {
        var request = multipart("/api/admin/import")
                .file(new MockMultipartFile("file", "templates.json", "application/json",
                        json.getBytes(StandardCharsets.UTF_8)))
                .param("kind", "templates").param("dryRun", "true")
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
    @DisplayName("템플릿 미리보기는 추가·변경·그대로·오류를 가르고 데이터를 바꾸지 않는다")
    void 미리보기는_행을_가르고_데이터를_바꾸지_않는다() throws Exception {
        Long area1 = areaId("TAREA1");
        insertTemplate("T-SAME", "같음", area1, TemplateBase.START, 3, null, null);
        insertTemplate("T-CHG", "옛 이름", area1, TemplateBase.START, 3, null, null);

        String body = previewOk(bundle(
                tpl("TBIZ", "NEW-1", "새 템플릿", "TAREA1", "END", "-2", null),
                tpl("TBIZ", "T-SAME", "같음", "TAREA1", "START", "3", null),
                tpl("TBIZ", "t-chg", "새 이름", "TAREA1", "START", "4", null),
                tpl("TBIZ", "BAD-AREA", "이름", "NOPE", "START", "1", null),
                tpl("TBIZ", "BAD-BASE", "이름", "TAREA1", "MIDDLE", "1", null),
                tpl("TBIZ", "BAD-OFFSET", "이름", "TAREA1", "START", "9999", null),
                tpl("TBIZ", "DUP-1", "이름", "TAREA1", "START", "1", null),
                tpl("TBIZ", "DUP-1", "이름", "TAREA1", "START", "1", null)));

        assertThat((String) JsonPath.read(body, "$.kind")).isEqualTo("TEMPLATES");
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
                .andExpect(jsonPath("$.rows.items[2].key").value("TBIZ/T-CHG"))
                .andExpect(jsonPath("$.rows.items[2].changes[0].field").value("name"))
                .andExpect(jsonPath("$.rows.items[2].changes[0].before").value("옛 이름"))
                .andExpect(jsonPath("$.rows.items[2].changes[1].field").value("offset"))
                .andExpect(jsonPath("$.rows.items[3].errors[0].code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.rows.items[4].errors[0].code").value("INVALID"))
                .andExpect(jsonPath("$.rows.items[5].errors[0].code").value("OUT_OF_RANGE"))
                .andExpect(jsonPath("$.rows.items[6].errors[0].code").value("DUPLICATE"))
                .andExpect(jsonPath("$.rows.items[7].errors[0].code").value("DUPLICATE"));

        reload();
        assertThat(find("NEW-1")).isNull();
        assertThat(find("T-CHG").getName()).isEqualTo("옛 이름");
    }

    @Test
    @DisplayName("적용하면 템플릿을 만들고 고치며, 없는 선택 필드는 두고 null은 해제한다")
    void 적용하면_템플릿을_만들고_고친다() throws Exception {
        insertTemplate("T-CHG", "옛 이름", areaId("TAREA1"), TemplateBase.START, 3, 5, 7);
        String body = previewOk(bundle(
                tpl("TBIZ", "NEW-1", "새 템플릿", "TAREA1", "END", "-2", ",\"tags\":[\"a\",\"b\"]"),
                tpl("TBIZ", "T-CHG", "새 이름", "TAREA1", "START", "10", ",\"offsetShort\":null")));

        apply(body, "key-1", "[]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPLIED"));
        reload();

        TaskTemplate created = find("NEW-1");
        assertThat(created.getName()).isEqualTo("새 템플릿");
        assertThat(created.getBaseType()).isEqualTo(TemplateBase.END);
        assertThat(created.getOffsetDays()).isEqualTo(-2);
        assertThat(created.getTags()).containsExactly("a", "b");
        assertThat(created.isActive()).isTrue();

        TaskTemplate changed = find("T-CHG");
        assertThat(changed.getName()).isEqualTo("새 이름");
        assertThat(changed.getOffsetDays()).isEqualTo(10);
        assertThat(changed.getOffsetDaysLong()).isEqualTo(5);
        assertThat(changed.getOffsetDaysShort()).isNull();

        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'TEMPLATE_CREATE'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'TEMPLATE_UPDATE'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'IMPORT_APPLY'")).isEqualTo(1);
    }

    @Test
    @DisplayName("keepKeys로 고른 템플릿 변경은 적용하지 않는다")
    void keepKeys로_고른_변경은_유지된다() throws Exception {
        Long area1 = areaId("TAREA1");
        insertTemplate("T-1", "옛 이름 1", area1, TemplateBase.START, 3, null, null);
        insertTemplate("T-2", "옛 이름 2", area1, TemplateBase.START, 3, null, null);
        String body = previewOk(bundle(
                tpl("TBIZ", "T-1", "새 이름 1", "TAREA1", "START", "3", null),
                tpl("TBIZ", "T-2", "새 이름 2", "TAREA1", "START", "3", null)));

        apply(body, "key-1", "[\"TBIZ/T-1\"]").andExpect(status().isOk());
        reload();

        assertThat(find("T-1").getName()).isEqualTo("옛 이름 1");
        assertThat(find("T-2").getName()).isEqualTo("새 이름 2");
    }

    @Test
    @DisplayName("비활성 영역에는 추가할 수 없지만 영역이 그대로인 기존 템플릿 수정은 된다")
    void 비활성_영역_규칙은_서비스_수정과_같다() throws Exception {
        Long off = insertInactiveArea();
        insertTemplate("T-OFF", "옛 이름", off, TemplateBase.START, 3, null, null);

        String body = previewOk(bundle(
                tpl("TBIZ", "NEW-OFF", "새 템플릿", "TOFF", "START", "1", null),
                tpl("TBIZ", "T-OFF", "새 이름", "TOFF", "START", "3", null),
                tpl("TBIZ", "T-MOVE", "이동", "TOFF", "START", "3", null)));

        assertThat((Integer) JsonPath.read(body, "$.counts.error")).isEqualTo(2);
        assertThat((Integer) JsonPath.read(body, "$.counts.changed")).isEqualTo(1);
        mockMvc.perform(get("/api/admin/imports/{id}?size=100", (String) JsonPath.read(body, "$.id"))
                        .session(loginAsAdmin()))
                .andExpect(jsonPath("$.rows.items[0].errors[0].code").value("INACTIVE"))
                .andExpect(jsonPath("$.rows.items[1].status").value("CHANGE"))
                .andExpect(jsonPath("$.rows.items[2].errors[0].code").value("INACTIVE"));
    }

    @Test
    @DisplayName("미리보기 뒤에 같은 키의 템플릿이 먼저 생기면 PREVIEW_STALE 409다")
    void 미리보기_뒤에_바뀌면_409다() throws Exception {
        String body = previewOk(bundle(
                tpl("TBIZ", "NEW-1", "새 템플릿", "TAREA1", "START", "1", null)));
        insertTemplate("NEW-1", "끼어든 템플릿", areaId("TAREA1"), TemplateBase.START, 1, null, null);

        apply(body, "key-1", "[]")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PREVIEW_STALE"));
        assertThat(find("NEW-1").getName()).isEqualTo("끼어든 템플릿");
    }
}
