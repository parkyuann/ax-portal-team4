package com.axportal.knowledge;

import com.axportal.knowledge.NlpKnowledgeClient.IntentIndexEntry;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * NLP01~NLP03 의도 관리.
 *
 * NLP 색인은 목으로 바꾼다. 아무것도 하지 않으면 성공으로 본다. 색인 실패 때 저장이
 * 되돌아가는지는 IntentIndexFailureTest가, 허용 경로 설정은 IntentScreenAllowListTest가
 * 따로 본다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class IntentAdminTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @MockitoBean NlpKnowledgeClient nlpKnowledgeClient;

    /** jdbc로 DB를 직접 고친 뒤 영속성 컨텍스트의 낡은 값을 버린다. */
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

    private MockHttpSession admin() throws Exception {
        return login("t-admin@example.com", "테스트관리자");
    }

    private MockHttpSession assignee() throws Exception {
        return login("t-active@example.com", "테스트활성1");
    }

    private Long businessId() {
        return jdbc.queryForObject("SELECT id FROM businesses WHERE code = 'TBIZ'", Long.class);
    }

    private Long insertOtherBusiness() {
        jdbc.update("""
                INSERT INTO businesses (code, name, display_order, active)
                VALUES ('TBIZ2', '다른 사업', 2, true)""");
        return jdbc.queryForObject("SELECT id FROM businesses WHERE code = 'TBIZ2'", Long.class);
    }

    private Long insertQa(Long businessId, String key, boolean active) {
        jdbc.update("""
                INSERT INTO qa_items (business_id, qa_key, question, answer, active)
                VALUES (?, ?, '질문', '답', ?)""", businessId, key, active);
        return jdbc.queryForObject(
                "SELECT id FROM qa_items WHERE business_id = ? AND qa_key = ?",
                Long.class, businessId, key);
    }

    private Long insertDocument(Long businessId, String title, boolean active) {
        jdbc.update("""
                INSERT INTO document_types (business_id, code, name, display_order, active)
                VALUES (?, ?, '지침', 1, true)""", businessId, "T" + title);
        Long type = jdbc.queryForObject(
                "SELECT id FROM document_types WHERE business_id = ? AND code = ?",
                Long.class, businessId, "T" + title);
        jdbc.update("""
                INSERT INTO documents
                    (business_id, title, document_type_id, effective_date, source_type,
                     storage_path, file_name, file_size, index_status, active, created_by)
                VALUES (?, ?, ?, DATE '2026-11-01', 'FILE', ?, ?, 1024, 'READY', ?,
                        (SELECT id FROM users WHERE email = 't-admin@example.com'))
                """, businessId, title, type, "docs/" + title + ".pdf", title + ".pdf", active);
        return jdbc.queryForObject(
                "SELECT id FROM documents WHERE business_id = ? AND title = ?",
                Long.class, businessId, title);
    }

    private String writeBody(String key, String targetType, String targetKey) {
        return """
                {"businessId":"%d","key":"%s","name":"%s 의도",
                 "targetType":"%s","targetKey":"%s"}"""
                .formatted(businessId(), key, key, targetType, targetKey);
    }

    private ResultActions postIntent(MockHttpSession session, String body) throws Exception {
        return mockMvc.perform(post("/api/admin/intents")
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(csrf()));
    }

    private ResultActions patchIntent(MockHttpSession session, String id, String body)
            throws Exception {
        return mockMvc.perform(patch("/api/admin/intents/" + id)
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(csrf()));
    }

    private record Created(String id, int version) {
    }

    private Created create(MockHttpSession session, String key, String targetType,
                           String targetKey) throws Exception {
        MvcResult result = postIntent(session, writeBody(key, targetType, targetKey))
                .andExpect(status().isCreated())
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        return new Created(JsonPath.read(body, "$.id"), JsonPath.read(body, "$.version"));
    }

    /** 대상 컬럼 세 개를 그대로 읽는다. 종류에 맞는 하나만 값이 있어야 한다. */
    private Map<String, Object> targetColumns(String id) {
        return jdbc.queryForMap("""
                SELECT target_qa_id, target_document_id, target_screen_path
                  FROM intents WHERE id = ?""", Long.valueOf(id));
    }

    private Long auditCount(String action) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action = ?", Long.class, action);
    }

    // =====================================================
    // 권한
    // =====================================================

    @Test
    @DisplayName("관리자가 아니면 세 API 모두 403이다")
    void 관리자가_아니면_거부한다() throws Exception {
        Created created = create(admin(), "INT-1", "SCREEN", "/tasks");
        MockHttpSession session = assignee();

        mockMvc.perform(get("/api/admin/intents")
                        .param("businessId", String.valueOf(businessId()))
                        .session(session))
                .andExpect(status().isForbidden());
        postIntent(session, writeBody("INT-2", "SCREEN", "/tasks"))
                .andExpect(status().isForbidden());
        patchIntent(session, created.id(), """
                {"name":"변경","version":%d}""".formatted(created.version()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("CSRF 토큰이 없으면 등록과 수정이 403이다")
    void csrf가_없으면_거부한다() throws Exception {
        Created created = create(admin(), "INT-1", "SCREEN", "/tasks");

        mockMvc.perform(post("/api/admin/intents")
                        .session(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(writeBody("INT-2", "SCREEN", "/tasks")))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/admin/intents/" + created.id())
                        .session(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"변경","version":%d}""".formatted(created.version())))
                .andExpect(status().isForbidden());
    }

    // =====================================================
    // NLP02 등록
    // =====================================================

    @Test
    @DisplayName("QA 대상은 Q&A 키로 해석해 target_qa_id에만 저장한다")
    void qa_대상을_등록한다() throws Exception {
        Long qa = insertQa(businessId(), "FAQ-1", true);

        MvcResult result = postIntent(admin(), writeBody("int-1", "QA", "faq-1"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.key").value("INT-1"))
                .andExpect(jsonPath("$.targetType").value("QA"))
                .andExpect(jsonPath("$.targetKey").value("FAQ-1"))
                .andExpect(jsonPath("$.active").value(true))
                .andReturn();

        String id = JsonPath.read(
                result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.id");
        Map<String, Object> columns = targetColumns(id);
        assertThat(((Number) columns.get("target_qa_id")).longValue()).isEqualTo(qa);
        assertThat(columns.get("target_document_id")).isNull();
        assertThat(columns.get("target_screen_path")).isNull();
        assertThat(auditCount("INTENT_CREATE")).isEqualTo(1);
        // 예시가 아직 없어도 의도는 색인에 올린다
        verify(nlpKnowledgeClient).syncIntent(any());
    }

    @Test
    @DisplayName("DOC 대상은 문서 id로 target_document_id에만 저장한다")
    void doc_대상을_등록한다() throws Exception {
        Long doc = insertDocument(businessId(), "지침", true);

        MvcResult result = postIntent(admin(), writeBody("INT-1", "DOC", String.valueOf(doc)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.targetType").value("DOC"))
                .andExpect(jsonPath("$.targetKey").value(String.valueOf(doc)))
                .andReturn();

        String id = JsonPath.read(
                result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.id");
        Map<String, Object> columns = targetColumns(id);
        assertThat(((Number) columns.get("target_document_id")).longValue()).isEqualTo(doc);
        assertThat(columns.get("target_qa_id")).isNull();
        assertThat(columns.get("target_screen_path")).isNull();
    }

    @Test
    @DisplayName("SCREEN 대상은 경로를 target_screen_path에만 저장한다")
    void screen_대상을_등록한다() throws Exception {
        MvcResult result = postIntent(admin(), writeBody("INT-1", "SCREEN", "/tasks/today"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.targetType").value("SCREEN"))
                .andExpect(jsonPath("$.targetKey").value("/tasks/today"))
                .andReturn();

        String id = JsonPath.read(
                result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.id");
        Map<String, Object> columns = targetColumns(id);
        assertThat(columns.get("target_screen_path")).isEqualTo("/tasks/today");
        assertThat(columns.get("target_qa_id")).isNull();
        assertThat(columns.get("target_document_id")).isNull();
    }

    @Test
    @DisplayName("대소문자만 다른 키도 중복이다")
    void 중복_키는_409다() throws Exception {
        MockHttpSession session = admin();
        create(session, "INT-1", "SCREEN", "/tasks");

        postIntent(session, writeBody("int-1", "SCREEN", "/tasks"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INTENT_KEY_EXISTS"));
    }

    @Test
    @DisplayName("필수값이 비었거나 정의되지 않은 targetType이면 422다")
    void 필수값과_종류를_검사한다() throws Exception {
        MockHttpSession session = admin();

        postIntent(session, """
                {"businessId":"%d","key":"","name":" ","targetType":"SCREEN","targetKey":"/tasks"}"""
                .formatted(businessId()))
                .andExpect(status().isUnprocessableContent());
        postIntent(session, writeBody("INT-1", "OTHER", "/tasks"))
                .andExpect(status().isUnprocessableContent());
        postIntent(session, """
                {"businessId":"%d","key":"INT-1","name":"이름","targetType":"SCREEN"}"""
                .formatted(businessId()))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    @DisplayName("없는 사업과 비활성 사업에는 등록할 수 없다")
    void 사업을_검사한다() throws Exception {
        MockHttpSession session = admin();

        postIntent(session, """
                {"businessId":"999999","key":"INT-1","name":"이름",
                 "targetType":"SCREEN","targetKey":"/tasks"}""")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("businessId"));

        jdbc.update("UPDATE businesses SET active = false WHERE code = 'TBIZ'");
        reload();
        postIntent(session, writeBody("INT-1", "SCREEN", "/tasks"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("businessId"));
    }

    @Test
    @DisplayName("QA 대상이 없거나 다른 사업 것이면 NOT_FOUND, 비활성이면 INACTIVE다")
    void qa_대상을_검사한다() throws Exception {
        MockHttpSession session = admin();
        insertQa(businessId(), "OFF-1", false);
        Long other = insertOtherBusiness();
        insertQa(other, "OTHER-1", true);

        postIntent(session, writeBody("INT-1", "QA", "NONE"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("targetKey"))
                .andExpect(jsonPath("$.error.fields[0].code").value("NOT_FOUND"));
        postIntent(session, writeBody("INT-2", "QA", "OTHER-1"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("NOT_FOUND"));
        postIntent(session, writeBody("INT-3", "QA", "OFF-1"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("INACTIVE"));
    }

    @Test
    @DisplayName("DOC 대상이 다른 사업 것이면 NOT_FOUND, 비활성이면 INACTIVE, 형식이 틀리면 INVALID다")
    void doc_대상을_검사한다() throws Exception {
        MockHttpSession session = admin();
        Long off = insertDocument(businessId(), "내린 지침", false);
        Long other = insertDocument(insertOtherBusiness(), "남의 지침", true);

        postIntent(session, writeBody("INT-1", "DOC", String.valueOf(other)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("NOT_FOUND"));
        postIntent(session, writeBody("INT-2", "DOC", String.valueOf(off)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("INACTIVE"));
        postIntent(session, writeBody("INT-3", "DOC", "abc"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("INVALID"));
        postIntent(session, writeBody("INT-4", "DOC", "999999"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("SCREEN 경로가 내부 경로 형식이 아니면 422다")
    void screen_형식을_검사한다() throws Exception {
        MockHttpSession session = admin();
        List<String> bad = List.of(
                "tasks", "//evil.example.com", "/a/../b", "/a?x=1", "/a#top",
                "https://evil.example.com/a", "/a b", "/" + "a".repeat(500));

        int n = 0;
        for (String path : bad) {
            postIntent(session, writeBody("INT-" + n++, "SCREEN", path))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.fields[0].field").value("targetKey"));
        }
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM intents", Long.class)).isZero();
    }

    // =====================================================
    // NLP01 목록
    // =====================================================

    @Test
    @DisplayName("목록은 q 없이도 나오고 이름과 키로 찾으며 targetKey를 거꾸로 채운다")
    void 목록을_찾는다() throws Exception {
        MockHttpSession session = admin();
        insertQa(businessId(), "FAQ-1", true);
        Long doc = insertDocument(businessId(), "지침", true);
        create(session, "LEAVE", "QA", "FAQ-1");
        create(session, "GUIDE", "DOC", String.valueOf(doc));
        create(session, "PAGE", "SCREEN", "/tasks");

        mockMvc.perform(get("/api/admin/intents")
                        .param("businessId", String.valueOf(businessId()))
                        .session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].targetKey").value("FAQ-1"))
                .andExpect(jsonPath("$.items[1].targetKey").value(String.valueOf(doc)))
                .andExpect(jsonPath("$.items[2].targetKey").value("/tasks"));

        mockMvc.perform(get("/api/admin/intents")
                        .param("businessId", String.valueOf(businessId()))
                        .param("q", "guide")
                        .session(session))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].key").value("GUIDE"));
    }

    @Test
    @DisplayName("목록에는 그 사업의 의도만 나오고 조건이 틀리면 400이나 403이다")
    void 목록_조건을_검사한다() throws Exception {
        MockHttpSession session = admin();
        create(session, "INT-1", "SCREEN", "/tasks");
        Long other = insertOtherBusiness();
        jdbc.update("""
                INSERT INTO intents (business_id, intent_key, name, target_type, target_screen_path)
                VALUES (?, 'INT-9', '다른 사업 의도', 'SCREEN', '/tasks')""", other);

        mockMvc.perform(get("/api/admin/intents")
                        .param("businessId", String.valueOf(businessId()))
                        .session(session))
                .andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(get("/api/admin/intents")
                        .param("businessId", "999999")
                        .session(session))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/intents")
                        .param("businessId", String.valueOf(businessId()))
                        .param("size", "101")
                        .session(session))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
        mockMvc.perform(get("/api/admin/intents")
                        .param("businessId", "abc")
                        .session(session))
                .andExpect(status().isBadRequest());
    }

    // =====================================================
    // NLP03 수정
    // =====================================================

    @Test
    @DisplayName("보낸 필드만 바꾸고 색인에 알리며 감사 기록에는 필드 이름만 남긴다")
    void 보낸_필드만_바꾼다() throws Exception {
        MockHttpSession session = admin();
        Created created = create(session, "INT-1", "SCREEN", "/tasks");
        clearInvocations(nlpKnowledgeClient); // 준비용 등록의 색인 호출은 세지 않는다

        patchIntent(session, created.id(), """
                {"name":"새 이름","version":%d}""".formatted(created.version()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("새 이름"))
                .andExpect(jsonPath("$.targetKey").value("/tasks"))
                .andExpect(jsonPath("$.version").value(created.version() + 1));

        ArgumentCaptor<IntentIndexEntry> captor = ArgumentCaptor.forClass(IntentIndexEntry.class);
        verify(nlpKnowledgeClient).syncIntent(captor.capture());
        assertThat(captor.getValue().name()).isEqualTo("새 이름");
        assertThat(captor.getValue().targetType()).isEqualTo("SCREEN");
        assertThat(captor.getValue().targetKey()).isEqualTo("/tasks");
        // 이름만 바꾸면 예시 준비는 부르지 않는다
        verify(nlpKnowledgeClient, never()).prepareExamples(any(), any());

        String fields = jdbc.queryForObject("""
                SELECT changes->>'fields' FROM audit_logs
                 WHERE action = 'INTENT_UPDATE' AND target_id = ?""", String.class, created.id());
        assertThat(fields).isEqualTo("name");
    }

    @Test
    @DisplayName("종류를 바꾸려면 targetKey도 필요하고 바꾸면 이전 대상 컬럼이 비워진다")
    void 종류를_바꾼다() throws Exception {
        MockHttpSession session = admin();
        insertQa(businessId(), "FAQ-1", true);
        Long doc = insertDocument(businessId(), "지침", true);
        Created created = create(session, "INT-1", "QA", "FAQ-1");

        patchIntent(session, created.id(), """
                {"targetType":"DOC","version":%d}""".formatted(created.version()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("targetKey"))
                .andExpect(jsonPath("$.error.fields[0].code").value("REQUIRED"));

        patchIntent(session, created.id(), """
                {"targetType":"DOC","targetKey":"%d","version":%d}"""
                .formatted(doc, created.version()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.targetType").value("DOC"))
                .andExpect(jsonPath("$.targetKey").value(String.valueOf(doc)));

        Map<String, Object> columns = targetColumns(created.id());
        assertThat(columns.get("target_qa_id")).isNull();
        assertThat(((Number) columns.get("target_document_id")).longValue()).isEqualTo(doc);
        assertThat(columns.get("target_screen_path")).isNull();
    }

    @Test
    @DisplayName("targetKey만 보내면 지금 종류로 해석한다")
    void 종류_없이_대상만_바꾼다() throws Exception {
        MockHttpSession session = admin();
        Created created = create(session, "INT-1", "SCREEN", "/tasks");

        patchIntent(session, created.id(), """
                {"targetKey":"/documents","version":%d}""".formatted(created.version()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.targetType").value("SCREEN"))
                .andExpect(jsonPath("$.targetKey").value("/documents"));

        patchIntent(session, created.id(), """
                {"targetKey":"/a/../b","version":%d}""".formatted(created.version() + 1))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("INVALID_PATH"));
    }

    @Test
    @DisplayName("다른 대상으로 바꿀 때는 비활성·남의 사업 대상을 거부한다")
    void 바꿀_대상을_검사한다() throws Exception {
        MockHttpSession session = admin();
        Created created = create(session, "INT-1", "SCREEN", "/tasks");
        insertQa(businessId(), "OFF-1", false);
        Long other = insertDocument(insertOtherBusiness(), "남의 지침", true);

        patchIntent(session, created.id(), """
                {"targetType":"QA","targetKey":"OFF-1","version":%d}"""
                .formatted(created.version()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("INACTIVE"));
        patchIntent(session, created.id(), """
                {"targetType":"DOC","targetKey":"%d","version":%d}"""
                .formatted(other, created.version()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("같은 대상을 다시 보내면 대상이 내려가 있어도 이름은 수정된다")
    void 같은_대상은_검사하지_않는다() throws Exception {
        MockHttpSession session = admin();
        Long qa = insertQa(businessId(), "FAQ-1", true);
        Created created = create(session, "INT-1", "QA", "FAQ-1");
        jdbc.update("UPDATE qa_items SET active = false WHERE id = ?", qa);
        reload();

        patchIntent(session, created.id(), """
                {"name":"고친 이름","targetType":"QA","targetKey":"faq-1","version":%d}"""
                .formatted(created.version()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("고친 이름"))
                .andExpect(jsonPath("$.targetKey").value("FAQ-1"));
    }

    @Test
    @DisplayName("바뀐 것이 없는 수정은 버전도 색인도 감사 기록도 건드리지 않는다")
    void 빈_수정은_아무것도_하지_않는다() throws Exception {
        MockHttpSession session = admin();
        Created created = create(session, "INT-1", "SCREEN", "/tasks");
        clearInvocations(nlpKnowledgeClient); // 준비용 등록의 색인 호출은 세지 않는다

        patchIntent(session, created.id(), """
                {"name":"INT-1 의도","targetKey":"/tasks","version":%d}"""
                .formatted(created.version()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(created.version()));

        verify(nlpKnowledgeClient, never()).syncIntent(any());
        verify(nlpKnowledgeClient, never()).prepareExamples(any(), any());
        assertThat(auditCount("INTENT_UPDATE")).isZero();
    }

    @Test
    @DisplayName("내렸다가 다시 올리며 색인에 active를 알린다")
    void 활성_상태를_바꾼다() throws Exception {
        MockHttpSession session = admin();
        Created created = create(session, "INT-1", "SCREEN", "/tasks");
        clearInvocations(nlpKnowledgeClient); // 준비용 등록의 색인 호출은 세지 않는다

        patchIntent(session, created.id(), """
                {"active":false,"version":%d}""".formatted(created.version()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        patchIntent(session, created.id(), """
                {"active":true,"version":%d}""".formatted(created.version() + 1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));

        ArgumentCaptor<IntentIndexEntry> captor = ArgumentCaptor.forClass(IntentIndexEntry.class);
        verify(nlpKnowledgeClient, org.mockito.Mockito.times(2)).syncIntent(captor.capture());
        assertThat(captor.getAllValues()).extracting(IntentIndexEntry::active)
                .containsExactly(false, true);
        // 내리고 올릴 때마다 그 사업의 예시 목록을 다시 준비한다
        verify(nlpKnowledgeClient, org.mockito.Mockito.times(2))
                .prepareExamples(org.mockito.ArgumentMatchers.eq(businessId()), any());
    }

    @Test
    @DisplayName("version이 다르면 409이고 없는 의도는 404다")
    void 낡은_version과_없는_의도() throws Exception {
        MockHttpSession session = admin();
        Created created = create(session, "INT-1", "SCREEN", "/tasks");

        patchIntent(session, created.id(), """
                {"name":"변경","version":%d}""".formatted(created.version() + 7))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("VERSION_CONFLICT"));
        patchIntent(session, "999999", """
                {"name":"변경","version":1}""")
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("수정에서 공백만 보낸 이름은 422다")
    void 공백만_보내면_422다() throws Exception {
        MockHttpSession session = admin();
        Created created = create(session, "INT-1", "SCREEN", "/tasks");

        patchIntent(session, created.id(), """
                {"name":"   ","version":%d}""".formatted(created.version()))
                .andExpect(status().isUnprocessableContent());
    }

    // =====================================================
    // 보강
    // =====================================================

    @Test
    @DisplayName("active=false로 등록할 수 있다")
    void 비활성으로_등록한다() throws Exception {
        postIntent(admin(), """
                {"businessId":"%d","key":"INT-1","name":"이름",
                 "targetType":"SCREEN","targetKey":"/tasks","active":false}"""
                .formatted(businessId()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    @DisplayName("키가 100자, 이름이 200자를 넘으면 422다")
    void 긴_값은_422다() throws Exception {
        MockHttpSession session = admin();

        postIntent(session, writeBody("K".repeat(101), "SCREEN", "/tasks"))
                .andExpect(status().isUnprocessableContent());
        postIntent(session, """
                {"businessId":"%d","key":"INT-1","name":"%s",
                 "targetType":"SCREEN","targetKey":"/tasks"}"""
                .formatted(businessId(), "가".repeat(201)))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    @DisplayName("다른 Q&A로 대상을 바꾸면 target_qa_id가 바뀌고 감사 기록에 남는다")
    void qa_대상을_다른_qa로_바꾼다() throws Exception {
        MockHttpSession session = admin();
        insertQa(businessId(), "FAQ-1", true);
        Long second = insertQa(businessId(), "FAQ-2", true);
        Created created = create(session, "INT-1", "QA", "FAQ-1");

        patchIntent(session, created.id(), """
                {"targetKey":"faq-2","version":%d}""".formatted(created.version()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.targetType").value("QA"))
                .andExpect(jsonPath("$.targetKey").value("FAQ-2"));

        assertThat(((Number) targetColumns(created.id()).get("target_qa_id")).longValue())
                .isEqualTo(second);
        String fields = jdbc.queryForObject("""
                SELECT changes->>'fields' FROM audit_logs
                 WHERE action = 'INTENT_UPDATE' AND target_id = ?""", String.class, created.id());
        assertThat(fields).isEqualTo("targetKey");
    }

    @Test
    @DisplayName("수정 요청에 businessId나 key를 보내면 422이고 아무것도 바뀌지 않는다")
    void 사업과_키는_바꿀_수_없다() throws Exception {
        MockHttpSession session = admin();
        Long other = insertOtherBusiness();
        Created created = create(session, "INT-1", "SCREEN", "/tasks");

        // 모르는 필드는 거부한다. 명세 NLP03이 Patch에서 businessId와 key를 뺐다
        patchIntent(session, created.id(), """
                {"businessId":"%d","name":"새 이름","version":%d}"""
                .formatted(other, created.version()))
                .andExpect(status().isUnprocessableContent());
        patchIntent(session, created.id(), """
                {"key":"NEW-KEY","name":"새 이름","version":%d}"""
                .formatted(created.version()))
                .andExpect(status().isUnprocessableContent());

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT business_id, intent_key, name FROM intents WHERE id = ?",
                Long.valueOf(created.id()));
        assertThat(((Number) row.get("business_id")).longValue()).isEqualTo(businessId());
        assertThat(row.get("intent_key")).isEqualTo("INT-1");
        assertThat(row.get("name")).isEqualTo("INT-1 의도");
    }

    @Test
    @DisplayName("경로의 id 형식이 틀리면 400이다")
    void 경로_id_형식이_틀리면_400이다() throws Exception {
        patchIntent(admin(), "abc", """
                {"name":"변경","version":1}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
    }
}