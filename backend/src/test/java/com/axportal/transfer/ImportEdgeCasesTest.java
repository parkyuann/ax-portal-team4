package com.axportal.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.axportal.knowledge.IntentRepository;
import com.axportal.knowledge.QaItemRepository;
import com.axportal.knowledge.domain.Intent;
import com.axportal.knowledge.domain.IntentTargetType;
import com.axportal.knowledge.domain.QaItem;
import com.axportal.lookup.BusinessRepository;
import com.axportal.lookup.domain.Business;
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

/** 설정 가져오기(IMP06)의 경계 사례. 종류마다 같은 틀을 쓰는 부분의 권한·상태·오류를 모아 본다. */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class ImportEdgeCasesTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired BusinessRepository businessRepository;
    @Autowired QaItemRepository qaItemRepository;
    @Autowired IntentRepository intentRepository;

    // ---- 도우미 ----

    private void reload() {
        em.flush();
        em.clear();
    }

    private MockHttpSession login(String email, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","name":"%s"}""".formatted(email, name))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private MockHttpSession loginAsAdmin() throws Exception {
        return login("t-admin@example.com", "테스트관리자");
    }

    private MockHttpSession loginAsSecondAdmin() throws Exception {
        jdbc.update("""
                INSERT INTO users (name, email, provider, provider_id, status)
                VALUES ('두번째관리자', 't-admin2@example.com', 'TEST', 't-admin2@example.com', 'ACTIVE')
                """);
        jdbc.update("""
                INSERT INTO user_roles (user_id, role, scope_type)
                VALUES ((SELECT id FROM users WHERE email = 't-admin2@example.com'), 'ADMIN', 'GLOBAL')
                """);
        return login("t-admin2@example.com", "두번째관리자");
    }

    private Long businessId() {
        return jdbc.queryForObject("SELECT id FROM businesses WHERE code = 'TBIZ'", Long.class);
    }

    private static String bundle(String kind, String... records) {
        return "{\"formatVersion\":1,\"kind\":\"" + kind
                + "\",\"exportedAt\":\"2026-11-24T00:00:00Z\",\"records\":["
                + String.join(",", records) + "]}";
    }

    private static String holiday(String date, String name) {
        return "{\"date\":\"" + date + "\",\"name\":\"" + name + "\",\"source\":\"MANUAL\"}";
    }

    private static String qa(String key) {
        return "{\"businessCode\":\"TBIZ\",\"key\":\"" + key
                + "\",\"question\":\"질문\",\"answer\":\"답\",\"active\":true}";
    }

    private static String intent(String code, String qaKey) {
        return "{\"businessCode\":\"TBIZ\",\"code\":\"" + code + "\",\"name\":\"의도\","
                + "\"targetType\":\"QA\",\"targetQaKey\":\"" + qaKey + "\",\"active\":true,\"examples\":[]}";
    }

    private Long insertQa(String key, boolean active) {
        return qaItemRepository.saveAndFlush(
                QaItem.create(businessId(), key, "질문", "답", null, null, active)).getId();
    }

    private void deactivateBusiness() {
        Business business = businessRepository.findAll().stream()
                .filter(b -> "TBIZ".equals(b.getCode())).findFirst().orElseThrow();
        business.update(null, false, null);
        businessRepository.saveAndFlush(business);
    }

    private ResultActions upload(MockHttpSession session, String kind, String json) throws Exception {
        var request = multipart("/api/admin/import")
                .file(new MockMultipartFile("file", kind + ".json", "application/json",
                        json.getBytes(StandardCharsets.UTF_8)))
                .param("kind", kind).param("dryRun", "true");
        if (session != null) {
            request.session(session);
        }
        request.with(csrf());
        return mockMvc.perform(request);
    }

    private String previewOk(String kind, String json) throws Exception {
        return upload(loginAsAdmin(), kind, json).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private static String id(String body) {
        return JsonPath.read(body, "$.id");
    }

    private ResultActions detail(MockHttpSession session, String body, String query) throws Exception {
        return mockMvc.perform(get("/api/admin/imports/{id}" + query, id(body)).session(session));
    }

    private ResultActions apply(MockHttpSession session, String body, String key) throws Exception {
        return mockMvc.perform(post("/api/admin/imports/{id}/apply", id(body))
                .session(session).with(csrf())
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"skipErrorRows":true,"previewRevision":"%s"}"""
                        .formatted((String) JsonPath.read(body, "$.previewRevision"))));
    }

    private ResultActions cancel(MockHttpSession session, String body) throws Exception {
        return mockMvc.perform(post("/api/admin/imports/{id}/cancel", id(body))
                .session(session).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{}"));
    }

    // ---- 휴일 오류 행 ----

    @Test
    @DisplayName("휴일 행 오류: API 출처, 연도 범위, 이름 길이, 필수·알 수 없는 필드")
    void 휴일_오류_행의_사유를_알려_준다() throws Exception {
        String body = previewOk("settings", bundle("settings",
                "{\"date\":\"2027-01-01\",\"name\":\"가\",\"source\":\"API\"}",
                holiday("1999-01-01", "너무 이른 해"),
                holiday("2101-01-01", "너무 먼 해"),
                holiday("2027-02-01", "가".repeat(201)),
                "{\"date\":\"2027-03-01\"}",
                "{\"date\":\"2027-04-01\",\"name\":\"x\",\"foo\":1}"));

        assertThat((Integer) JsonPath.read(body, "$.counts.error")).isEqualTo(6);
        detail(loginAsAdmin(), body, "?size=100")
                .andExpect(jsonPath("$.rows.items[0].errors[0].code").value("NOT_APPLICABLE"))
                .andExpect(jsonPath("$.rows.items[0].errors[0].field").value("source"))
                .andExpect(jsonPath("$.rows.items[1].errors[0].code").value("INVALID"))
                .andExpect(jsonPath("$.rows.items[2].errors[0].code").value("INVALID"))
                .andExpect(jsonPath("$.rows.items[3].errors[0].code").value("TOO_LONG"))
                .andExpect(jsonPath("$.rows.items[4].errors[0].code").value("REQUIRED"))
                .andExpect(jsonPath("$.rows.items[4].errors[0].field").value("name"))
                .andExpect(jsonPath("$.rows.items[5].errors[0].code").value("UNKNOWN_FIELD"));
    }

    // ---- 조회 ----

    @Test
    @DisplayName("행 조회는 rowStatus로 거르고 페이지로 나누며, 설정에는 MISSING이 없다")
    void 행_조회_조건을_검사한다() throws Exception {
        String body = previewOk("settings", bundle("settings",
                holiday("2027-12-25", "성탄절"),
                holiday("2027-02-30", "없는 날"),
                holiday("2027-13-01", "없는 달")));
        MockHttpSession admin = loginAsAdmin();

        detail(admin, body, "?rowStatus=ERROR")
                .andExpect(jsonPath("$.rows.items.length()").value(2));
        detail(admin, body, "?rowStatus=ADD")
                .andExpect(jsonPath("$.rows.items.length()").value(1));
        detail(admin, body, "?rowStatus=MISSING")
                .andExpect(jsonPath("$.rows.items.length()").value(0));
        detail(admin, body, "?page=2&size=2")
                .andExpect(jsonPath("$.rows.items.length()").value(1))
                .andExpect(jsonPath("$.rows.totalElements").value(3))
                .andExpect(jsonPath("$.rows.totalPages").value(2));
    }

    @Test
    @DisplayName("다른 관리자의 조회·적용·취소는 모두 404다")
    void 다른_관리자는_작업을_볼_수_없다() throws Exception {
        String body = previewOk("settings", bundle("settings", holiday("2027-12-25", "성탄절")));
        MockHttpSession other = loginAsSecondAdmin();

        detail(other, body, "").andExpect(status().isNotFound());
        apply(other, body, "key-1").andExpect(status().isNotFound());
        cancel(other, body).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM holidays WHERE holiday_date = DATE '2027-12-25'",
                Integer.class)).isZero();
    }

    // ---- 취소와 만료 ----

    @Test
    @DisplayName("설정 작업의 취소는 되풀이해도 같고, 취소한 작업은 적용할 수 없다")
    void 설정_작업을_취소한다() throws Exception {
        String body = previewOk("settings", bundle("settings", holiday("2027-12-25", "성탄절")));
        MockHttpSession admin = loginAsAdmin();

        cancel(admin, body).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        cancel(admin, body).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        apply(admin, body, "key-1").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_IMPORT_STATE"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM holidays WHERE holiday_date = DATE '2027-12-25'",
                Integer.class)).isZero();
    }

    @Test
    @DisplayName("만료된 설정 미리보기는 EXPIRED이고 적용·취소는 409다")
    void 만료된_설정_미리보기는_적용할_수_없다() throws Exception {
        String body = previewOk("settings", bundle("settings", holiday("2027-12-25", "성탄절")));
        MockHttpSession admin = loginAsAdmin();
        jdbc.update("UPDATE import_jobs SET expires_at = now() - interval '1 minute' WHERE id = ?",
                Long.valueOf(id(body)));
        reload();

        detail(admin, body, "").andExpect(jsonPath("$.job.status").value("EXPIRED"));
        apply(admin, body, "key-1").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_IMPORT_STATE"));
        cancel(admin, body).andExpect(status().isConflict());
    }

    // ---- 권한 ----

    @Test
    @DisplayName("qa·intents도 로그인이 없으면 401, 관리자가 아니면 403이다")
    void 종류와_관계없이_관리자만_올릴_수_있다() throws Exception {
        MockHttpSession lead = login("t-lead1@example.com", "테스트리더1");
        for (String kind : new String[] {"qa", "intents"}) {
            String json = bundle(kind, kind.equals("qa") ? qa("QA-1") : intent("IN-1", "QA-1"));
            upload(null, kind, json).andExpect(status().isUnauthorized());
            upload(lead, kind, json).andExpect(status().isForbidden());
        }
    }

    // ---- 사업·대상 상태 ----

    @Test
    @DisplayName("비활성 사업에는 Q&A와 의도를 추가할 수 없다")
    void 비활성_사업에는_추가할_수_없다() throws Exception {
        insertQa("QA-1", true);
        deactivateBusiness();

        String qaBody = previewOk("qa", bundle("qa", qa("NEW-1")));
        detail(loginAsAdmin(), qaBody, "")
                .andExpect(jsonPath("$.rows.items[0].status").value("ERROR"))
                .andExpect(jsonPath("$.rows.items[0].errors[0].code").value("INACTIVE"))
                .andExpect(jsonPath("$.rows.items[0].errors[0].field").value("businessCode"));

        String intentBody = previewOk("intents", bundle("intents", intent("NEW-1", "QA-1")));
        detail(loginAsAdmin(), intentBody, "")
                .andExpect(jsonPath("$.rows.items[0].status").value("ERROR"))
                .andExpect(jsonPath("$.rows.items[0].errors[0].code").value("INACTIVE"))
                .andExpect(jsonPath("$.rows.items[0].errors[0].field").value("businessCode"));
    }

    @Test
    @DisplayName("꺼진 Q&A를 가리키는 의도는 오류 행이다")
    void 꺼진_QA를_가리키는_의도는_오류다() throws Exception {
        insertQa("QA-OFF", false);

        String body = previewOk("intents", bundle("intents", intent("NEW-1", "QA-OFF")));

        detail(loginAsAdmin(), body, "")
                .andExpect(jsonPath("$.rows.items[0].status").value("ERROR"))
                .andExpect(jsonPath("$.rows.items[0].errors[0].code").value("INACTIVE"))
                .andExpect(jsonPath("$.rows.items[0].errors[0].field").value("targetQaKey"));
    }

    @Test
    @DisplayName("미리보기 뒤에 같은 코드의 의도가 먼저 생기면 PREVIEW_STALE 409다")
    void 의도_미리보기_뒤에_바뀌면_409다() throws Exception {
        Long qaId = insertQa("QA-1", true);
        String body = previewOk("intents", bundle("intents", intent("NEW-1", "QA-1")));
        intentRepository.saveAndFlush(Intent.create(businessId(), "NEW-1", "끼어든 의도",
                IntentTargetType.QA, qaId, null, null, true));

        apply(loginAsAdmin(), body, "key-1")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PREVIEW_STALE"));
        reload();
        assertThat(intentRepository.findByBusinessIdOrderByIdAsc(businessId()).stream()
                .filter(i -> i.getIntentKey().equals("NEW-1")).findFirst().orElseThrow().getName())
                .isEqualTo("끼어든 의도");
    }
}
