package com.axportal.transfer;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/** IMP05 설정 내보내기. 테스트가 넣은 행은 EXP- 접두 코드로 골라서 본다. */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class SettingsExportTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;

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

    private MockHttpSession admin() throws Exception {
        return login("t-admin@example.com", "테스트관리자");
    }

    private Long businessId() {
        return jdbc.queryForObject("SELECT id FROM businesses WHERE code = 'TBIZ'", Long.class);
    }

    private Long insertId(String sql, Object... args) {
        return jdbc.queryForObject(sql + " RETURNING id", Long.class, args);
    }

    private Long area(Long business, String code, boolean crossRead) {
        return insertId("""
                INSERT INTO areas (business_id, code, name, allow_cross_area_read)
                VALUES (?, ?, ?, ?)""", business, code, code + " 영역", crossRead);
    }

    private Long orgUnit(Long business, String code, boolean isPublic) {
        return insertId("""
                INSERT INTO org_units (business_id, code, name, is_public)
                VALUES (?, ?, ?, ?)""", business, code, code + " 조직", isPublic);
    }

    private Long template(Long business, String key, Long areaId, boolean active) {
        return insertId("""
                INSERT INTO task_templates
                    (business_id, template_key, name, stage, area_id, tags, base_type,
                     offset_days, active)
                VALUES (?, ?, ?, '준비', ?, ARRAY['x','y']::text[], 'START', 3, ?)""",
                business, key, key + " 템플릿", areaId, active);
    }

    private Long qa(Long business, String key, boolean active) {
        return insertId("""
                INSERT INTO qa_items (business_id, qa_key, question, answer, active)
                VALUES (?, ?, '질문입니다', '답변입니다', ?)""", business, key, active);
    }

    private Long intentToQa(Long business, String key, Long qaId) {
        return insertId("""
                INSERT INTO intents (business_id, intent_key, name, target_type, target_qa_id)
                VALUES (?, ?, ?, 'QA', ?)""", business, key, key + " 의도", qaId);
    }

    private Long intentToScreen(Long business, String key, String path) {
        return insertId("""
                INSERT INTO intents (business_id, intent_key, name, target_type, target_screen_path)
                VALUES (?, ?, ?, 'SCREEN', ?)""", business, key, key + " 의도", path);
    }

    private void example(Long intentId, String question, boolean active) {
        jdbc.update("""
                INSERT INTO intent_examples (intent_id, question, active)
                VALUES (?, ?, ?)""", intentId, question, active);
    }

    private void holiday(String date, String name, String source) {
        jdbc.update("""
                INSERT INTO holidays (holiday_date, name, source)
                VALUES (?::date, ?, ?)""", date, name, source);
    }

    private ResultActions export(MockHttpSession session, String query) throws Exception {
        return mockMvc.perform(get("/api/admin/export?" + query).session(session));
    }

    // =====================================================
    // 권한과 요청 검사
    // =====================================================

    @Test
    @DisplayName("로그인하지 않으면 401, 관리자가 아니면 403이다")
    void 관리자만_내보낼_수_있다() throws Exception {
        mockMvc.perform(get("/api/admin/export?kind=lists"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/export?kind=lists")
                        .session(login("t-lead1@example.com", "테스트리더1")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("kind가 없거나 틀리거나 businessId 형식이 틀리면 400이고 없는 사업은 403이다")
    void 요청_조건을_검사한다() throws Exception {
        MockHttpSession session = admin();

        for (String query : new String[]{"kind=nope", "kind=lists&businessId=abc"}) {
            export(session, query)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
        }
        mockMvc.perform(get("/api/admin/export").session(session))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
        export(session, "kind=lists&businessId=999999").andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("파일 형식은 formatVersion, kind, exportedAt, records이고 첨부 파일로 내려간다")
    void 파일_형식을_지킨다() throws Exception {
        export(admin(), "kind=lists&businessId=" + businessId())
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("attachment")))
                .andExpect(header().string("Content-Disposition", containsString("settings-lists.json")))
                .andExpect(jsonPath("$.formatVersion").value(1))
                .andExpect(jsonPath("$.kind").value("lists"))
                .andExpect(jsonPath("$.exportedAt").exists())
                .andExpect(jsonPath("$.records").isArray());
    }

    // =====================================================
    // kind별 내용
    // =====================================================

    @Test
    @DisplayName("lists는 사업, 영역, 조직 단위를 코드로 담는다")
    void 목록을_내보낸다() throws Exception {
        Long biz = businessId();
        area(biz, "EXP-A1", true);
        orgUnit(biz, "EXP-O1", true);

        export(admin(), "kind=lists&businessId=" + biz)
                .andExpect(jsonPath("$.records[?(@.list=='businesses')]").value(hasSize(1)))
                .andExpect(jsonPath("$.records[?(@.list=='businesses' && @.code=='TBIZ')]").isNotEmpty())
                .andExpect(jsonPath("$.records[?(@.list=='areas' && @.code=='EXP-A1')].businessCode")
                        .value("TBIZ"))
                .andExpect(jsonPath("$.records[?(@.list=='areas' && @.code=='EXP-A1')].allowCrossAreaRead")
                        .value(true))
                .andExpect(jsonPath("$.records[?(@.list=='org-units' && @.code=='EXP-O1')].isPublic")
                        .value(true))
                .andExpect(jsonPath("$.records[?(@.code=='EXP-A1')].id").isEmpty())
                .andExpect(jsonPath("$.records[?(@.code=='EXP-A1')].version").isEmpty());
    }

    @Test
    @DisplayName("templates는 영역 id 대신 영역 코드를 담고 비활성도 포함하며 문서 연결은 뺀다")
    void 템플릿을_내보낸다() throws Exception {
        Long biz = businessId();
        Long areaId = area(biz, "EXP-A1", false);
        template(biz, "EXP-T1", areaId, true);
        template(biz, "EXP-T2", areaId, false);

        export(admin(), "kind=templates&businessId=" + biz)
                .andExpect(jsonPath("$.records[?(@.key=='EXP-T1')].businessCode").value("TBIZ"))
                .andExpect(jsonPath("$.records[?(@.key=='EXP-T1')].areaCode").value("EXP-A1"))
                .andExpect(jsonPath("$.records[?(@.key=='EXP-T1')].base").value("START"))
                .andExpect(jsonPath("$.records[?(@.key=='EXP-T1')].offset").value(3))
                .andExpect(jsonPath("$.records[?(@.key=='EXP-T1')].tags[*]").value(hasItems("x", "y")))
                .andExpect(jsonPath("$.records[?(@.key=='EXP-T1')].active").value(true))
                .andExpect(jsonPath("$.records[?(@.key=='EXP-T2')].active").value(false))
                .andExpect(jsonPath("$.records[?(@.key=='EXP-T1')].documentId").isEmpty())
                .andExpect(jsonPath("$.records[?(@.key=='EXP-T1')].areaId").isEmpty());
    }

    @Test
    @DisplayName("qa는 문서와 쪽을 뺀 질문과 답변을 담는다")
    void 지식_답변을_내보낸다() throws Exception {
        Long biz = businessId();
        qa(biz, "EXP-Q1", true);
        qa(biz, "EXP-Q2", false);

        export(admin(), "kind=qa&businessId=" + biz)
                .andExpect(jsonPath("$.records[?(@.key=='EXP-Q1')].question").value("질문입니다"))
                .andExpect(jsonPath("$.records[?(@.key=='EXP-Q1')].answer").value("답변입니다"))
                .andExpect(jsonPath("$.records[?(@.key=='EXP-Q1')].active").value(true))
                .andExpect(jsonPath("$.records[?(@.key=='EXP-Q2')].active").value(false))
                .andExpect(jsonPath("$.records[?(@.key=='EXP-Q1')].documentId").isEmpty())
                .andExpect(jsonPath("$.records[?(@.key=='EXP-Q1')].pageNo").isEmpty());
    }

    @Test
    @DisplayName("intents는 Q&A 대상은 키로, 화면 대상은 경로로 담고 예시를 의도 안에 넣는다")
    void 의도를_내보낸다() throws Exception {
        Long biz = businessId();
        Long qaId = qa(biz, "EXP-Q1", true);
        Long toQa = intentToQa(biz, "EXP-I1", qaId);
        intentToScreen(biz, "EXP-I2", "/schedule");
        example(toQa, "예시 하나", true);
        example(toQa, "예시 둘", false);

        export(admin(), "kind=intents&businessId=" + biz)
                .andExpect(jsonPath("$.records[?(@.code=='EXP-I1')].targetType").value("QA"))
                .andExpect(jsonPath("$.records[?(@.code=='EXP-I1')].targetQaKey").value("EXP-Q1"))
                .andExpect(jsonPath("$.records[?(@.code=='EXP-I1')].examples[*].question")
                        .value(hasItems("예시 하나", "예시 둘")))
                .andExpect(jsonPath("$.records[?(@.code=='EXP-I1')].examples[*].active")
                        .value(hasItems(true, false)))
                .andExpect(jsonPath("$.records[?(@.code=='EXP-I2')].targetType").value("SCREEN"))
                .andExpect(jsonPath("$.records[?(@.code=='EXP-I2')].targetScreenPath").value("/schedule"))
                .andExpect(jsonPath("$.records[?(@.code=='EXP-I2')].targetQaKey").isEmpty())
                .andExpect(jsonPath("$.records[?(@.code=='EXP-I2')].examples").value(hasSize(1)));
    }

    @Test
    @DisplayName("settings는 직접 입력한 휴무일을 담고 API 공휴일은 뺀다")
    void 휴무일을_내보낸다() throws Exception {
        holiday("2026-12-31", "EXP-휴무일", "MANUAL");
        holiday("2026-12-25", "EXP-공휴일", "API");

        export(admin(), "kind=settings")
                .andExpect(jsonPath("$.records[?(@.name=='EXP-휴무일')].date").value("2026-12-31"))
                .andExpect(jsonPath("$.records[?(@.name=='EXP-휴무일')].source").value("MANUAL"))
                .andExpect(jsonPath("$.records[?(@.name=='EXP-공휴일')]").isEmpty());
    }

    @Test
    void 명세의_설정값을_내보내고_예약_실행_상태는_제외한다() throws Exception {
        jdbc.update("""
                INSERT INTO settings (setting_key, setting_value)
                VALUES ('confidence_threshold', '0.8'), ('due_soon_days', '5'),
                       ('alert_last_run_date', '2026-11-25'), ('ask_answer_threshold', '0.92')
                """);

        export(admin(), "kind=settings")
                .andExpect(jsonPath("$.records[?(@.settingKey=='confidence_threshold')].settingValue").value("0.8"))
                .andExpect(jsonPath("$.records[?(@.settingKey=='due_soon_days')].settingValue").value("5"))
                .andExpect(jsonPath("$.records[?(@.settingKey=='ask_answer_threshold')].settingValue").value("0.92"))
                .andExpect(jsonPath("$.records[?(@.settingKey=='alert_last_run_date')]").isEmpty());
    }

    // =====================================================
    // businessId
    // =====================================================

    @Test
    @DisplayName("businessId를 주면 그 사업만, 주지 않으면 모든 사업을 담는다")
    void 사업_범위를_따른다() throws Exception {
        Long biz = businessId();
        Long other = insertId("INSERT INTO businesses (code, name) VALUES ('EXP-OTHER', '다른 사업')");
        area(biz, "EXP-A1", false);
        area(other, "EXP-A9", false);
        MockHttpSession session = admin();

        export(session, "kind=lists&businessId=" + biz)
                .andExpect(jsonPath("$.records[?(@.code=='EXP-A1')]").isNotEmpty())
                .andExpect(jsonPath("$.records[?(@.code=='EXP-A9')]").isEmpty());
        export(session, "kind=lists")
                .andExpect(jsonPath("$.records[?(@.code=='EXP-A1')]").isNotEmpty())
                .andExpect(jsonPath("$.records[?(@.code=='EXP-A9')].businessCode").value("EXP-OTHER"))
                .andExpect(jsonPath("$.records[?(@.list=='businesses' && @.code=='EXP-OTHER')]").isNotEmpty());
    }

    private Long document(Long business, String title) {
        Long type = insertId("""
                INSERT INTO document_types (business_id, code, name, display_order, active)
                VALUES (?, ?, '지침', 1, true)""", business, "T" + title);
        return insertId("""
                INSERT INTO documents
                    (business_id, title, document_type_id, effective_date, source_type,
                     storage_path, file_name, file_size, index_status, active, created_by)
                VALUES (?, ?, ?, DATE '2026-11-01', 'FILE', ?, ?, 1024, 'READY', true,
                        (SELECT id FROM users WHERE email = 't-admin@example.com'))""",
                business, title, type, "docs/" + title + ".pdf", title + ".pdf");
    }

    private Long intentToDoc(Long business, String key, Long documentId) {
        return insertId("""
                INSERT INTO intents (business_id, intent_key, name, target_type, target_document_id)
                VALUES (?, ?, ?, 'DOC', ?)""", business, key, key + " 의도", documentId);
    }

    @Test
    @DisplayName("문서 대상 의도와 Q&A 근거는 내부 ID 없이 PDF 해시와 쪽으로 내보낸다")
    void 문서_대상_의도와_QA_근거를_내보낸다() throws Exception {
        Long biz = businessId();
        Long docId = document(biz, "EXP-문서");
        String hash = "a".repeat(64);
        jdbc.update("UPDATE documents SET file_hash = ? WHERE id = ?", hash, docId);
        intentToDoc(biz, "EXP-I-DOC", docId);
        intentToScreen(biz, "EXP-I-SCR", "/schedule");
        jdbc.update("""
                INSERT INTO qa_items (business_id, qa_key, question, answer, document_id, page_no, active)
                VALUES (?, 'EXP-Q-DOC', '문서 질문', '문서 답변', ?, 3, true)""", biz, docId);
        MockHttpSession session = admin();

        export(session, "kind=intents&businessId=" + biz)
                .andExpect(jsonPath("$.records[?(@.code=='EXP-I-DOC')].targetDocumentSha256").value(hash))
                .andExpect(jsonPath("$.records[?(@.code=='EXP-I-SCR')]").isNotEmpty());
        export(session, "kind=qa&businessId=" + biz)
                .andExpect(jsonPath("$.records[?(@.key=='EXP-Q-DOC')].answer").value("문서 답변"))
                .andExpect(jsonPath("$.records[?(@.key=='EXP-Q-DOC')].documentId").isEmpty())
                .andExpect(jsonPath("$.records[?(@.key=='EXP-Q-DOC')].documentSha256").value(hash))
                .andExpect(jsonPath("$.records[?(@.key=='EXP-Q-DOC')].page").value(3));
    }
}
