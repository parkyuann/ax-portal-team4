package com.axportal.knowledge;

import com.axportal.knowledge.NlpKnowledgeClient.QaIndexEntry;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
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
import jakarta.persistence.EntityManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * NLP07~NLP09 지식 답변 관리.
 *
 * NLP 색인은 목으로 바꾼다. 아무것도 하지 않으면 성공으로 본다. 색인 실패 때
 * 저장이 되돌아가는지는 트랜잭션 밖에서 봐야 해서 QaIndexFailureTest가 따로 본다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class QaAdminTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @MockitoBean NlpKnowledgeClient nlpKnowledgeClient;

    /**
     * 영속성 컨텍스트를 비운다.
     *
     * 테스트가 한 트랜잭션이라 API가 읽은 엔티티가 그대로 남아 있다. jdbc로 DB를 직접
     * 고쳐도 findById는 캐시의 예전 값을 돌려준다. 비우고 나야 바뀐 값을 읽는다.
     */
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

    private Long insertType(Long businessId) {
        jdbc.update("""
                INSERT INTO document_types (business_id, code, name, display_order, active)
                VALUES (?, 'TDT1', '지침', 1, true)""", businessId);
        return jdbc.queryForObject(
                "SELECT id FROM document_types WHERE business_id = ? AND code = 'TDT1'",
                Long.class, businessId);
    }

    /** 쪽수를 아는 파일 문서. pageCount가 null이면 색인 전 문서다. */
    private Long insertDocument(Long businessId, String title, Integer pageCount, boolean active) {
        Long type = insertType(businessId);
        jdbc.update("""
                INSERT INTO documents
                    (business_id, title, document_type_id, effective_date, source_type,
                     storage_path, file_name, file_size, page_count, index_status, active,
                     created_by)
                VALUES (?, ?, ?, DATE '2026-11-01', 'FILE', ?, ?, 1024, ?, 'READY', ?,
                        (SELECT id FROM users WHERE email = 't-admin@example.com'))
                """, businessId, title, type, "docs/" + title + ".pdf", title + ".pdf",
                pageCount, active);
        return jdbc.queryForObject(
                "SELECT id FROM documents WHERE business_id = ? AND title = ?",
                Long.class, businessId, title);
    }

    private String writeBody(String key, String question, String extra) {
        return """
                {"businessId":"%d","key":"%s","question":"%s","answer":"답변입니다."%s}"""
                .formatted(businessId(), key, question, extra);
    }

    private ResultActions postQa(MockHttpSession session, String body) throws Exception {
        return mockMvc.perform(post("/api/admin/qa")
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(csrf()));
    }

    private ResultActions patchQa(MockHttpSession session, String id, String body)
            throws Exception {
        return mockMvc.perform(patch("/api/admin/qa/" + id)
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(csrf()));
    }

    private record Created(String id, int version) {
    }

    private Created create(MockHttpSession session, String key, String question)
            throws Exception {
        MvcResult result = postQa(session, writeBody(key, question, ""))
                .andExpect(status().isCreated())
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        return new Created(JsonPath.read(body, "$.id"), JsonPath.read(body, "$.version"));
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
        MockHttpSession session = assignee();
        Created created = create(admin(), "FAQ-1", "휴가는 어떻게 쓰나요?");

        mockMvc.perform(get("/api/admin/qa")
                        .param("businessId", String.valueOf(businessId()))
                        .session(session))
                .andExpect(status().isForbidden());
        postQa(session, writeBody("FAQ-2", "질문", ""))
                .andExpect(status().isForbidden());
        patchQa(session, created.id(), """
                {"answer":"변경","version":%d}""".formatted(created.version()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("CSRF 토큰이 없으면 등록과 수정이 403이다")
    void csrf가_없으면_거부한다() throws Exception {
        Created created = create(admin(), "FAQ-1", "질문");

        mockMvc.perform(post("/api/admin/qa")
                        .session(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(writeBody("FAQ-2", "질문", "")))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/admin/qa/" + created.id())
                        .session(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"answer":"변경","version":%d}""".formatted(created.version())))
                .andExpect(status().isForbidden());
    }

    // =====================================================
    // NLP08 등록
    // =====================================================

    @Test
    @DisplayName("관리자는 Q&A를 등록한다. 색인에도 보낸다")
    void qa를_등록한다() throws Exception {
        postQa(admin(), writeBody("FAQ-1", "휴가는 어떻게 쓰나요?", ""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.key").value("FAQ-1"))
                .andExpect(jsonPath("$.question").value("휴가는 어떻게 쓰나요?"))
                .andExpect(jsonPath("$.answer").value("답변입니다."))
                .andExpect(jsonPath("$.documentId").doesNotExist())
                .andExpect(jsonPath("$.page").doesNotExist())
                .andExpect(jsonPath("$.active").value(true));

        ArgumentCaptor<QaIndexEntry> captor = ArgumentCaptor.forClass(QaIndexEntry.class);
        verify(nlpKnowledgeClient).syncQa(captor.capture());
        assertThat(captor.getValue().key()).isEqualTo("FAQ-1");
        assertThat(captor.getValue().active()).isTrue();
        assertThat(auditCount("QA_CREATE")).isEqualTo(1);
    }

    @Test
    @DisplayName("키는 대문자로 맞춰 저장한다")
    void 키를_대문자로_맞춘다() throws Exception {
        postQa(admin(), writeBody("faq-1", "질문", ""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.key").value("FAQ-1"));
    }

    @Test
    @DisplayName("대소문자만 다른 키도 중복이다")
    void 중복_키는_409다() throws Exception {
        MockHttpSession session = admin();
        create(session, "FAQ-1", "질문");

        postQa(session, writeBody("faq-1", "다른 질문", ""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("QA_KEY_EXISTS"));
    }

    @Test
    @DisplayName("필수값이 비어 있으면 422다")
    void 필수값이_없으면_422다() throws Exception {
        postQa(admin(), """
                {"businessId":"%d","key":"FAQ-1","question":"","answer":" "}"""
                .formatted(businessId()))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    @DisplayName("질문이 1000자를 넘으면 422다")
    void 긴_질문은_422다() throws Exception {
        postQa(admin(), writeBody("FAQ-1", "가".repeat(1001), ""))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    @DisplayName("없는 사업에는 등록할 수 없다")
    void 없는_사업은_422다() throws Exception {
        postQa(admin(), """
                {"businessId":"999999","key":"FAQ-1","question":"질문","answer":"답"}""")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("businessId"));
    }

    @Test
    @DisplayName("근거 문서와 쪽을 붙여 등록한다")
    void 문서와_쪽을_붙인다() throws Exception {
        Long doc = insertDocument(businessId(), "지침", 10, true);

        postQa(admin(), writeBody("FAQ-1", "질문",
                ",\"documentId\":\"%d\",\"page\":3".formatted(doc)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.documentId").value(String.valueOf(doc)))
                .andExpect(jsonPath("$.page").value(3));
    }

    @Test
    @DisplayName("다른 사업의 문서는 붙일 수 없다")
    void 다른_사업_문서는_422다() throws Exception {
        Long other = insertOtherBusiness();
        Long doc = insertDocument(other, "남의 지침", 10, true);

        postQa(admin(), writeBody("FAQ-1", "질문",
                ",\"documentId\":\"%d\"".formatted(doc)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("documentId"))
                .andExpect(jsonPath("$.error.fields[0].code").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("비활성 문서는 붙일 수 없다")
    void 비활성_문서는_422다() throws Exception {
        Long doc = insertDocument(businessId(), "내린 지침", 10, false);

        postQa(admin(), writeBody("FAQ-1", "질문",
                ",\"documentId\":\"%d\"".formatted(doc)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("INACTIVE"));
    }

    @Test
    @DisplayName("문서 없이 쪽만 보내면 422다")
    void 문서_없는_쪽은_422다() throws Exception {
        postQa(admin(), writeBody("FAQ-1", "질문", ",\"page\":1"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("page"))
                .andExpect(jsonPath("$.error.fields[0].code").value("NO_DOCUMENT"));
    }

    @Test
    @DisplayName("문서의 쪽수를 넘는 쪽은 422다")
    void 쪽수를_넘으면_422다() throws Exception {
        Long doc = insertDocument(businessId(), "지침", 10, true);

        postQa(admin(), writeBody("FAQ-1", "질문",
                ",\"documentId\":\"%d\",\"page\":11".formatted(doc)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("OUT_OF_RANGE"));
    }

    @Test
    @DisplayName("쪽수를 모르는 문서에는 쪽을 붙일 수 없다")
    void 쪽수를_모르면_422다() throws Exception {
        Long doc = insertDocument(businessId(), "색인 전 지침", null, true);

        postQa(admin(), writeBody("FAQ-1", "질문",
                ",\"documentId\":\"%d\",\"page\":1".formatted(doc)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("PAGE_COUNT_UNKNOWN"));
    }

    // =====================================================
    // NLP07 목록
    // =====================================================

    @Test
    @DisplayName("목록은 q 없이도 나오고 질문과 키로 찾는다")
    void 목록을_찾는다() throws Exception {
        MockHttpSession session = admin();
        create(session, "LEAVE-1", "휴가는 어떻게 쓰나요?");
        create(session, "PAY-1", "급여일은 언제인가요?");

        mockMvc.perform(get("/api/admin/qa")
                        .param("businessId", String.valueOf(businessId()))
                        .session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2));

        mockMvc.perform(get("/api/admin/qa")
                        .param("businessId", String.valueOf(businessId()))
                        .param("q", "휴가")
                        .session(session))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].key").value("LEAVE-1"));

        mockMvc.perform(get("/api/admin/qa")
                        .param("businessId", String.valueOf(businessId()))
                        .param("q", "pay")
                        .session(session))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].key").value("PAY-1"));
    }

    @Test
    @DisplayName("size가 100을 넘으면 400이다")
    void 큰_size는_400이다() throws Exception {
        mockMvc.perform(get("/api/admin/qa")
                        .param("businessId", String.valueOf(businessId()))
                        .param("size", "101")
                        .session(admin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
    }

    // =====================================================
    // NLP09 수정
    // =====================================================

    @Test
    @DisplayName("보내지 않은 필드는 그대로 두고 감사 기록에는 필드 이름만 남긴다")
    void 보낸_필드만_바꾼다() throws Exception {
        MockHttpSession session = admin();
        Created created = create(session, "FAQ-1", "질문");

        patchQa(session, created.id(), """
                {"answer":"새 답변","version":%d}""".formatted(created.version()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.question").value("질문"))
                .andExpect(jsonPath("$.answer").value("새 답변"))
                .andExpect(jsonPath("$.version").value(created.version() + 1));

        String fields = jdbc.queryForObject("""
                SELECT changes->>'fields' FROM audit_logs
                 WHERE action = 'QA_UPDATE' AND target_id = ?""", String.class, created.id());
        assertThat(fields).isEqualTo("answer");
    }

    @Test
    @DisplayName("Q&A 활성 상태 수정은 감사 기록에 전후 상태를 남긴다")
    void 활성_상태의_전후_값을_기록한다() throws Exception {
        MockHttpSession session = admin();
        Created created = create(session, "FAQ-1", "질문");

        patchQa(session, created.id(), """
                {"active":false,"version":%d}""".formatted(created.version()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        var changes = jdbc.queryForMap("""
                SELECT changes->>'activeBefore' AS before_value,
                       changes->>'activeAfter' AS after_value,
                       changes->>'fields' AS other_fields
                  FROM audit_logs WHERE action = 'QA_UPDATE' AND target_id = ?""", created.id());
        assertThat(changes).containsEntry("before_value", "true")
                .containsEntry("after_value", "false")
                .containsEntry("other_fields", null);
    }

    @Test
    @DisplayName("문서와 쪽은 null을 보내면 해제한다")
    void 문서와_쪽을_해제한다() throws Exception {
        MockHttpSession session = admin();
        Long doc = insertDocument(businessId(), "지침", 10, true);
        MvcResult result = postQa(session, writeBody("FAQ-1", "질문",
                ",\"documentId\":\"%d\",\"page\":3".formatted(doc)))
                .andExpect(status().isCreated())
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        String id = JsonPath.read(body, "$.id");
        int version = JsonPath.read(body, "$.version");

        patchQa(session, id, """
                {"documentId":null,"page":null,"version":%d}""".formatted(version))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentId").doesNotExist())
                .andExpect(jsonPath("$.page").doesNotExist());
    }

    @Test
    @DisplayName("문서만 떼고 쪽을 남기면 422다")
    void 문서만_떼면_422다() throws Exception {
        MockHttpSession session = admin();
        Long doc = insertDocument(businessId(), "지침", 10, true);
        MvcResult result = postQa(session, writeBody("FAQ-1", "질문",
                ",\"documentId\":\"%d\",\"page\":3".formatted(doc)))
                .andExpect(status().isCreated())
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);

        patchQa(session, JsonPath.read(body, "$.id"), """
                {"documentId":null,"version":%d}""".formatted((int) JsonPath.read(body, "$.version")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("NO_DOCUMENT"));
    }

    @Test
    @DisplayName("같은 문서를 다시 보내면 문서가 내려가 있어도 수정된다")
    void 같은_문서는_검사하지_않는다() throws Exception {
        MockHttpSession session = admin();
        Long doc = insertDocument(businessId(), "지침", 10, true);
        MvcResult result = postQa(session, writeBody("FAQ-1", "질문",
                ",\"documentId\":\"%d\",\"page\":3".formatted(doc)))
                .andExpect(status().isCreated())
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        jdbc.update("UPDATE documents SET active = false WHERE id = ?", doc);
        reload();

        patchQa(session, JsonPath.read(body, "$.id"), """
                {"question":"고친 질문","documentId":"%d","page":3,"version":%d}"""
                .formatted(doc, (int) JsonPath.read(body, "$.version")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.question").value("고친 질문"));
    }

    @Test
    @DisplayName("다른 문서로 바꿀 때는 비활성 문서를 거부한다")
    void 다른_문서로_바꿀_때는_검사한다() throws Exception {
        MockHttpSession session = admin();
        Created created = create(session, "FAQ-1", "질문");
        Long doc = insertDocument(businessId(), "내린 지침", 10, false);

        patchQa(session, created.id(), """
                {"documentId":"%d","version":%d}""".formatted(doc, created.version()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("INACTIVE"));
    }

    @Test
    @DisplayName("version이 다르면 409다")
    void 낡은_version은_409다() throws Exception {
        MockHttpSession session = admin();
        Created created = create(session, "FAQ-1", "질문");

        patchQa(session, created.id(), """
                {"answer":"변경","version":%d}""".formatted(created.version() + 7))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("VERSION_CONFLICT"));
    }

    @Test
    @DisplayName("없는 Q&A는 404다")
    void 없는_qa는_404다() throws Exception {
        patchQa(admin(), "999999", """
                {"answer":"변경","version":1}""")
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("비활성화하면 색인에 active=false로 알린다")
    void 비활성화를_색인에_알린다() throws Exception {
        MockHttpSession session = admin();
        Created created = create(session, "FAQ-1", "질문");

        patchQa(session, created.id(), """
                {"active":false,"version":%d}""".formatted(created.version()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        ArgumentCaptor<QaIndexEntry> captor = ArgumentCaptor.forClass(QaIndexEntry.class);
        verify(nlpKnowledgeClient, atLeastOnce()).syncQa(captor.capture());
        assertThat(captor.getValue().active()).isFalse();
        assertThat(auditCount("QA_UPDATE")).isEqualTo(1);
    }

    // =====================================================
    // 보강
    // =====================================================

    @Test
    @DisplayName("문서는 그대로 두고 쪽만 바꾼다. 쪽수를 넘으면 422다")
    void 쪽만_바꾼다() throws Exception {
        MockHttpSession session = admin();
        Long doc = insertDocument(businessId(), "지침", 10, true);
        MvcResult result = postQa(session, writeBody("FAQ-1", "질문",
                ",\"documentId\":\"%d\",\"page\":3".formatted(doc)))
                .andExpect(status().isCreated())
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        String id = JsonPath.read(body, "$.id");
        int version = JsonPath.read(body, "$.version");

        patchQa(session, id, """
                {"page":5,"version":%d}""".formatted(version))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentId").value(String.valueOf(doc)))
                .andExpect(jsonPath("$.page").value(5));

        patchQa(session, id, """
                {"page":11,"version":%d}""".formatted(version + 1))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("OUT_OF_RANGE"));
    }

    @Test
    @DisplayName("문서가 내려가 있어도 쪽은 바꿀 수 있다")
    void 내려간_문서의_쪽도_바꾼다() throws Exception {
        MockHttpSession session = admin();
        Long doc = insertDocument(businessId(), "지침", 10, true);
        MvcResult result = postQa(session, writeBody("FAQ-1", "질문",
                ",\"documentId\":\"%d\",\"page\":3".formatted(doc)))
                .andExpect(status().isCreated())
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        jdbc.update("UPDATE documents SET active = false WHERE id = ?", doc);
        reload();

        patchQa(session, JsonPath.read(body, "$.id"), """
                {"page":4,"version":%d}""".formatted((int) JsonPath.read(body, "$.version")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(4));
    }

    @Test
    @DisplayName("다른 사업의 문서로 바꿀 수 없다")
    void 수정에서도_다른_사업_문서는_422다() throws Exception {
        MockHttpSession session = admin();
        Created created = create(session, "FAQ-1", "질문");
        Long other = insertOtherBusiness();
        Long doc = insertDocument(other, "남의 지침", 10, true);

        patchQa(session, created.id(), """
                {"documentId":"%d","version":%d}""".formatted(doc, created.version()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("내렸다가 다시 올린다")
    void 다시_활성화한다() throws Exception {
        MockHttpSession session = admin();
        Created created = create(session, "FAQ-1", "질문");

        patchQa(session, created.id(), """
                {"active":false,"version":%d}""".formatted(created.version()))
                .andExpect(status().isOk());
        patchQa(session, created.id(), """
                {"active":true,"version":%d}""".formatted(created.version() + 1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));

        ArgumentCaptor<QaIndexEntry> captor = ArgumentCaptor.forClass(QaIndexEntry.class);
        verify(nlpKnowledgeClient, times(3)).syncQa(captor.capture());
        assertThat(captor.getValue().active()).isTrue();
    }

    @Test
    @DisplayName("바뀐 것이 없는 수정은 버전도 색인도 감사 기록도 건드리지 않는다")
    void 빈_수정은_아무것도_하지_않는다() throws Exception {
        MockHttpSession session = admin();
        Created created = create(session, "FAQ-1", "질문");

        patchQa(session, created.id(), """
                {"question":"질문","version":%d}""".formatted(created.version()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(created.version()));

        // 등록 때 한 번만 불렸다
        verify(nlpKnowledgeClient, times(1)).syncQa(any());
        assertThat(auditCount("QA_UPDATE")).isZero();
    }

    @Test
    @DisplayName("수정에서 공백만 보내면 422다")
    void 공백만_보내면_422다() throws Exception {
        MockHttpSession session = admin();
        Created created = create(session, "FAQ-1", "질문");

        patchQa(session, created.id(), """
                {"question":"   ","version":%d}""".formatted(created.version()))
                .andExpect(status().isUnprocessableContent());
        patchQa(session, created.id(), """
                {"answer":"   ","version":%d}""".formatted(created.version()))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    @DisplayName("비활성 사업에는 등록할 수 없다")
    void 비활성_사업은_422다() throws Exception {
        jdbc.update("UPDATE businesses SET active = false WHERE code = 'TBIZ'");
        reload();

        postQa(admin(), writeBody("FAQ-1", "질문", ""))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("businessId"));
    }

    @Test
    @DisplayName("문서 id 형식이 틀리면 422다")
    void 문서_id_형식이_틀리면_422다() throws Exception {
        postQa(admin(), writeBody("FAQ-1", "질문", ",\"documentId\":\"abc\""))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    @DisplayName("없는 사업의 목록은 403이고 쪽 번호가 0이면 400이다")
    void 목록_조건을_검사한다() throws Exception {
        MockHttpSession session = admin();

        mockMvc.perform(get("/api/admin/qa")
                        .param("businessId", "999999")
                        .session(session))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/qa")
                        .param("businessId", String.valueOf(businessId()))
                        .param("page", "0")
                        .session(session))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
        mockMvc.perform(get("/api/admin/qa")
                        .param("businessId", "abc")
                        .session(session))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("목록에는 그 사업의 Q&A만 나온다")
    void 목록은_사업별이다() throws Exception {
        MockHttpSession session = admin();
        create(session, "FAQ-1", "우리 사업 질문");
        Long other = insertOtherBusiness();
        jdbc.update("""
                INSERT INTO qa_items (business_id, qa_key, question, answer)
                VALUES (?, 'FAQ-9', '다른 사업 질문', '답')""", other);

        mockMvc.perform(get("/api/admin/qa")
                        .param("businessId", String.valueOf(businessId()))
                        .session(session))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].key").value("FAQ-1"));
    }

    @Test
    @DisplayName("active=false로 등록하면 색인에도 active=false로 보낸다")
    void 비활성으로_등록한다() throws Exception {
        postQa(admin(), writeBody("FAQ-1", "질문", ",\"active\":false"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active").value(false));

        ArgumentCaptor<QaIndexEntry> captor = ArgumentCaptor.forClass(QaIndexEntry.class);
        verify(nlpKnowledgeClient).syncQa(captor.capture());
        assertThat(captor.getValue().active()).isFalse();
    }

    @Test
    @DisplayName("수정 요청에 businessId나 key를 보내면 422이고 아무것도 바뀌지 않는다")
    void 사업과_키는_바꿀_수_없다() throws Exception {
        MockHttpSession session = admin();
        Long other = insertOtherBusiness();
        Created created = create(session, "FAQ-1", "질문");

        // 모르는 필드는 거부한다. 명세 NLP09가 Patch에서 businessId와 key를 뺐다
        patchQa(session, created.id(), """
                {"businessId":"%d","answer":"새 답변","version":%d}"""
                .formatted(other, created.version()))
                .andExpect(status().isUnprocessableContent());
        patchQa(session, created.id(), """
                {"key":"NEW-KEY","answer":"새 답변","version":%d}"""
                .formatted(created.version()))
                .andExpect(status().isUnprocessableContent());

        var row = jdbc.queryForMap(
                "SELECT business_id, qa_key, answer FROM qa_items WHERE id = ?",
                Long.valueOf(created.id()));
        assertThat(((Number) row.get("business_id")).longValue()).isEqualTo(businessId());
        assertThat(row.get("qa_key")).isEqualTo("FAQ-1");
        assertThat(row.get("answer")).isEqualTo("답변입니다.");
    }

    @Test
    @DisplayName("경로의 id 형식이 틀리면 400이다")
    void 경로_id_형식이_틀리면_400이다() throws Exception {
        patchQa(admin(), "abc", """
                {"answer":"변경","version":1}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
    }
}
