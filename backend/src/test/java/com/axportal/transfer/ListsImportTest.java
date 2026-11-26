package com.axportal.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.axportal.lookup.AreaRepository;
import com.axportal.lookup.OrgUnitRepository;
import com.axportal.lookup.domain.Area;
import com.axportal.lookup.domain.OrgUnit;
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

/** IMP06 설정 가져오기 중 lists(사업·영역·조직 단위). 픽스처의 사업 코드는 TBIZ다. */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class ListsImportTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired AreaRepository areaRepository;
    @Autowired OrgUnitRepository orgUnitRepository;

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

    private String businessName() {
        return jdbc.queryForObject("SELECT name FROM businesses WHERE code = 'TBIZ'", String.class);
    }

    private void insertArea(String code, String name, int order) {
        areaRepository.saveAndFlush(Area.create(businessId(), code, name, true, order, false));
    }

    private void insertOrgUnit(String code, String name, int order) {
        orgUnitRepository.saveAndFlush(OrgUnit.create(businessId(), code, name, true, order, false));
    }

    private static String bundle(String... records) {
        return "{\"formatVersion\":1,\"kind\":\"lists\",\"exportedAt\":\"2026-11-24T00:00:00Z\","
                + "\"records\":[" + String.join(",", records) + "]}";
    }

    /** extra는 ,"active":false 처럼 앞에 쉼표를 붙인 조각이다. */
    private static String business(String code, String name, String extra) {
        return "{\"list\":\"businesses\",\"code\":\"" + code + "\",\"name\":\"" + name + "\""
                + (extra == null ? "" : extra) + "}";
    }

    private static String child(String list, String businessCode, String code, String name,
                                String extra) {
        return "{\"list\":\"" + list + "\",\"businessCode\":\"" + businessCode + "\",\"code\":\""
                + code + "\",\"name\":\"" + name + "\"" + (extra == null ? "" : extra) + "}";
    }

    private String previewOk(String json) throws Exception {
        var request = multipart("/api/admin/import")
                .file(new MockMultipartFile("file", "lists.json", "application/json",
                        json.getBytes(StandardCharsets.UTF_8)))
                .param("kind", "lists").param("dryRun", "true")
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
    @DisplayName("분류 미리보기는 추가·변경·그대로·오류를 가르고 데이터를 바꾸지 않는다")
    void 미리보기는_행을_가르고_데이터를_바꾸지_않는다() throws Exception {
        insertArea("L-AREA", "옛 영역", 5);
        insertOrgUnit("L-ORG", "옛 조직", 1);

        String body = previewOk(bundle(
                business("NEWBIZ", "새 사업", null),
                business("TBIZ", businessName(), null),
                child("areas", "TBIZ", "L-AREA", "새 영역", ",\"allowCrossAreaRead\":true"),
                child("areas", "TBIZ", "NEW-AREA", "새 영역 2", null),
                child("org-units", "TBIZ", "L-ORG", "새 조직", null),
                child("areas", "NOPE", "X-1", "이름", null),
                child("areas", "TBIZ", "BAD-FIELD", "이름", ",\"isPublic\":true"),
                "{\"list\":\"bogus\",\"code\":\"X\",\"name\":\"이름\"}",
                child("areas", "NEWBIZ", "AREA-IN-NEW", "새 사업의 영역", null)));

        assertThat((String) JsonPath.read(body, "$.kind")).isEqualTo("LISTS");
        assertThat((Integer) JsonPath.read(body, "$.counts.added")).isEqualTo(3);
        assertThat((Integer) JsonPath.read(body, "$.counts.changed")).isEqualTo(2);
        assertThat((Integer) JsonPath.read(body, "$.counts.unchanged")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(body, "$.counts.error")).isEqualTo(3);

        mockMvc.perform(get("/api/admin/imports/{id}?size=100", (String) JsonPath.read(body, "$.id"))
                        .session(loginAsAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.items[0].status").value("ADD"))
                .andExpect(jsonPath("$.rows.items[0].key").value("businesses/NEWBIZ"))
                .andExpect(jsonPath("$.rows.items[1].status").value("UNCHANGED"))
                .andExpect(jsonPath("$.rows.items[2].status").value("CHANGE"))
                .andExpect(jsonPath("$.rows.items[2].key").value("areas/TBIZ/L-AREA"))
                .andExpect(jsonPath("$.rows.items[2].changes[0].field").value("name"))
                .andExpect(jsonPath("$.rows.items[2].changes[0].before").value("옛 영역"))
                .andExpect(jsonPath("$.rows.items[2].changes[1].field").value("allowCrossAreaRead"))
                .andExpect(jsonPath("$.rows.items[3].status").value("ADD"))
                .andExpect(jsonPath("$.rows.items[4].status").value("CHANGE"))
                .andExpect(jsonPath("$.rows.items[4].key").value("org-units/TBIZ/L-ORG"))
                .andExpect(jsonPath("$.rows.items[5].errors[0].code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.rows.items[6].errors[0].code").value("UNKNOWN_FIELD"))
                .andExpect(jsonPath("$.rows.items[7].errors[0].code").value("INVALID"))
                .andExpect(jsonPath("$.rows.items[8].status").value("ADD"))
                .andExpect(jsonPath("$.rows.items[8].key").value("areas/NEWBIZ/AREA-IN-NEW"));

        reload();
        assertThat(count("SELECT count(*) FROM businesses WHERE code = 'NEWBIZ'")).isZero();
        assertThat(jdbc.queryForObject("SELECT name FROM areas WHERE code = 'L-AREA'", String.class))
                .isEqualTo("옛 영역");
    }

    @Test
    @DisplayName("적용하면 사업을 먼저 만들어 같은 파일의 새 사업 아래 영역도 만들고, 없는 필드는 유지한다")
    void 적용하면_사업_영역_조직을_만들고_고친다() throws Exception {
        insertArea("L-AREA", "옛 영역", 5);
        insertOrgUnit("L-ORG", "옛 조직", 1);

        // 영역 행이 사업 행보다 앞에 있어도 적용 순서는 사업이 먼저다
        String body = previewOk(bundle(
                child("areas", "NEWBIZ", "AREA-IN-NEW", "새 사업의 영역", null),
                business("NEWBIZ", "새 사업", null),
                child("areas", "TBIZ", "L-AREA", "새 영역", ",\"allowCrossAreaRead\":true"),
                child("org-units", "TBIZ", "L-ORG", "새 조직", ",\"isPublic\":true")));

        apply(body, "key-1", "[]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPLIED"));
        reload();

        assertThat(jdbc.queryForObject("SELECT name FROM businesses WHERE code = 'NEWBIZ'", String.class))
                .isEqualTo("새 사업");
        assertThat(jdbc.queryForObject("SELECT active FROM businesses WHERE code = 'NEWBIZ'", Boolean.class))
                .isTrue();
        assertThat(count("SELECT count(*) FROM areas a JOIN businesses b ON b.id = a.business_id "
                + "WHERE b.code = 'NEWBIZ' AND a.code = 'AREA-IN-NEW'")).isEqualTo(1);

        assertThat(jdbc.queryForObject("SELECT name FROM areas WHERE code = 'L-AREA'", String.class))
                .isEqualTo("새 영역");
        assertThat(jdbc.queryForObject("SELECT allow_cross_area_read FROM areas WHERE code = 'L-AREA'",
                Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject("SELECT display_order FROM areas WHERE code = 'L-AREA'",
                Integer.class)).isEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT name FROM org_units WHERE code = 'L-ORG'", String.class))
                .isEqualTo("새 조직");
        assertThat(jdbc.queryForObject("SELECT is_public FROM org_units WHERE code = 'L-ORG'",
                Boolean.class)).isTrue();

        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'BUSINESS_CREATE'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'LOOKUP_CREATE'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'LOOKUP_UPDATE'")).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'IMPORT_APPLY'")).isEqualTo(1);
    }

    @Test
    @DisplayName("keepKeys로 고른 분류 변경은 적용하지 않는다")
    void keepKeys로_고른_변경은_유지된다() throws Exception {
        insertArea("L-1", "옛 영역 1", 1);
        insertArea("L-2", "옛 영역 2", 2);
        String body = previewOk(bundle(
                child("areas", "TBIZ", "L-1", "새 영역 1", null),
                child("areas", "TBIZ", "L-2", "새 영역 2", null)));

        apply(body, "key-1", "[\"areas/TBIZ/L-1\"]").andExpect(status().isOk());
        reload();

        assertThat(jdbc.queryForObject("SELECT name FROM areas WHERE code = 'L-1'", String.class))
                .isEqualTo("옛 영역 1");
        assertThat(jdbc.queryForObject("SELECT name FROM areas WHERE code = 'L-2'", String.class))
                .isEqualTo("새 영역 2");
    }

    @Test
    @DisplayName("파일이 비활성으로 두는 새 사업 아래에는 영역을 추가할 수 없다")
    void 비활성_사업_아래_추가는_오류다() throws Exception {
        String body = previewOk(bundle(
                business("NEWOFF", "꺼진 사업", ",\"active\":false"),
                child("areas", "NEWOFF", "A-1", "영역", null)));

        assertThat((Integer) JsonPath.read(body, "$.counts.added")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(body, "$.counts.error")).isEqualTo(1);
        mockMvc.perform(get("/api/admin/imports/{id}?size=100", (String) JsonPath.read(body, "$.id"))
                        .session(loginAsAdmin()))
                .andExpect(jsonPath("$.rows.items[1].errors[0].code").value("INACTIVE"));
    }

    @Test
    @DisplayName("활성으로 바꾸는 사업 변경을 유지하면서 그 아래 새 영역을 추가하면 422 KEEP_CONFLICT다")
    void 유지한_사업_아래_추가는_미리_거부한다() throws Exception {
        jdbc.update("UPDATE businesses SET active = false WHERE code = 'TBIZ'");
        reload();
        // 파일은 사업을 활성으로 바꾸고 그 아래 새 영역을 추가한다. 미리보기는 정상이다
        String body = previewOk(bundle(
                business("TBIZ", businessName(), ",\"active\":true"),
                child("areas", "TBIZ", "TNEWAREA", "새 영역", null)));

        // 사업 변경을 유지하면 사업은 비활성인 채로 남으므로 서비스 호출 전에 거부한다
        apply(body, "key-1", "[\"businesses/TBIZ\"]").andExpect(status().is(422));
        reload();

        assertThat(count("SELECT count(*) FROM areas WHERE code = 'TNEWAREA'")).isZero();
        assertThat(count("SELECT count(*) FROM businesses WHERE code = 'TBIZ' AND active = false"))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'IMPORT_APPLY'")).isZero();
    }

    @Test
    @DisplayName("행 키가 200자를 넘으면 미리보기에서 TOO_LONG 오류로 처리한다")
    void 행_키가_너무_길면_미리보기에서_오류다() throws Exception {
        // 키는 org-units/ + 사업 코드 + / + 코드라 두 코드가 100자면 211자다
        String businessCode = "A".repeat(100);
        String body = previewOk(bundle(
                business(businessCode, "긴 사업", null),
                child("org-units", businessCode, "B".repeat(100), "긴 조직", null)));

        assertThat((Integer) JsonPath.read(body, "$.counts.error")).isEqualTo(1);
        mockMvc.perform(get("/api/admin/imports/{id}?size=100", (String) JsonPath.read(body, "$.id"))
                        .session(loginAsAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.items[0].status").value("ADD"))
                .andExpect(jsonPath("$.rows.items[1].errors[0].code").value("TOO_LONG"))
                .andExpect(jsonPath("$.rows.items[1].errors[0].field").value("code"));
    }

    @Test
    @DisplayName("미리보기 뒤에 같은 코드의 영역이 먼저 생기면 PREVIEW_STALE 409다")
    void 미리보기_뒤에_바뀌면_409다() throws Exception {
        String body = previewOk(bundle(child("areas", "TBIZ", "NEW-AREA", "새 영역", null)));
        insertArea("NEW-AREA", "끼어든 영역", 1);

        apply(body, "key-1", "[]")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PREVIEW_STALE"));
        assertThat(jdbc.queryForObject("SELECT name FROM areas WHERE code = 'NEW-AREA'", String.class))
                .isEqualTo("끼어든 영역");
    }

    @Test
    @DisplayName("적용하면 기존 사업을 고치고 조직 단위를 추가하며 보내지 않은 필드는 유지한다")
    void 적용하면_사업을_고치고_조직_단위를_추가한다() throws Exception {
        int order = count("SELECT display_order FROM businesses WHERE code = 'TBIZ'");
        String body = previewOk(bundle(
                business("TBIZ", "바뀐 사업명", null),
                child("org-units", "TBIZ", "NEW-ORG", "새 조직", ",\"isPublic\":true")));

        apply(body, "key-1", "[]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPLIED"));
        reload();

        assertThat(jdbc.queryForObject("SELECT name FROM businesses WHERE code = 'TBIZ'", String.class))
                .isEqualTo("바뀐 사업명");
        assertThat(count("SELECT display_order FROM businesses WHERE code = 'TBIZ'")).isEqualTo(order);
        assertThat(count("SELECT count(*) FROM org_units o JOIN businesses b ON b.id = o.business_id "
                + "WHERE b.code = 'TBIZ' AND o.code = 'NEW-ORG' AND o.is_public = true")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'BUSINESS_UPDATE'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'LOOKUP_CREATE'")).isEqualTo(1);
    }

    @Test
    @DisplayName("파일이 active=false로 보낸 기존 사업은 비활성이 된다")
    void 적용하면_기존_사업을_비활성으로_바꾼다() throws Exception {
        String body = previewOk(bundle(business("TBIZ", businessName(), ",\"active\":false")));

        apply(body, "key-1", "[]").andExpect(status().isOk());
        reload();

        assertThat(jdbc.queryForObject("SELECT active FROM businesses WHERE code = 'TBIZ'", Boolean.class))
                .isFalse();
    }
}
