package com.axportal.knowledge;

import com.axportal.knowledge.NlpKnowledgeClient.ExampleIndexEntry;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * NLP04~NLP06 의도 예시 질문 관리.
 *
 * NLP 색인은 목으로 바꾼다. 아무것도 하지 않으면 성공으로 본다. 색인 실패 때 저장이
 * 되돌아가는지는 ExampleIndexFailureTest가 따로 본다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class IntentExampleAdminTest {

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

    private Long insertIntent(String key, boolean active) {
        jdbc.update("""
                INSERT INTO intents (business_id, intent_key, name, target_type,
                                     target_screen_path, active)
                VALUES (?, ?, '이름', 'SCREEN', '/tasks', ?)""", businessId(), key, active);
        return jdbc.queryForObject(
                "SELECT id FROM intents WHERE business_id = ? AND intent_key = ?",
                Long.class, businessId(), key);
    }

    private ResultActions postExample(MockHttpSession session, Object intentId, String question)
            throws Exception {
        return mockMvc.perform(post("/api/admin/intents/" + intentId + "/examples")
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"question":"%s"}""".formatted(question))
                .with(csrf()));
    }

    private ResultActions patchExample(MockHttpSession session, String id, String body)
            throws Exception {
        return mockMvc.perform(patch("/api/admin/examples/" + id)
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(csrf()));
    }

    private record Created(String id, int version) {
    }

    private Created create(MockHttpSession session, Long intentId, String question)
            throws Exception {
        MvcResult result = postExample(session, intentId, question)
                .andExpect(status().isCreated())
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        return new Created(JsonPath.read(body, "$.id"), JsonPath.read(body, "$.version"));
    }

    private Long auditCount(String action) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action = ?", Long.class, action);
    }

    /** 가장 마지막으로 NLP에 보낸 사업의 활성 예시 목록. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private List<ExampleIndexEntry> lastPrepared() {
        ArgumentCaptor<List<ExampleIndexEntry>> captor =
                ArgumentCaptor.forClass((Class) List.class);
        verify(nlpKnowledgeClient, atLeastOnce())
                .prepareExamples(eq(businessId()), captor.capture());
        return captor.getValue();
    }

    private void insertExample(Long intentId, String question, boolean active) {
        jdbc.update("""
                INSERT INTO intent_examples (intent_id, question, active)
                VALUES (?, ?, ?)""", intentId, question, active);
    }

    // =====================================================
    // 권한
    // =====================================================

    @Test
    @DisplayName("관리자가 아니면 세 API 모두 403이다")
    void 관리자가_아니면_거부한다() throws Exception {
        Long intent = insertIntent("INT-1", true);
        Created created = create(admin(), intent, "휴가는 어떻게 쓰나요?");
        MockHttpSession session = assignee();

        mockMvc.perform(get("/api/admin/intents/" + intent + "/examples").session(session))
                .andExpect(status().isForbidden());
        postExample(session, intent, "다른 질문").andExpect(status().isForbidden());
        patchExample(session, created.id(), """
                {"active":false,"version":%d}""".formatted(created.version()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("CSRF 토큰이 없으면 등록과 수정이 403이다")
    void csrf가_없으면_거부한다() throws Exception {
        Long intent = insertIntent("INT-1", true);
        Created created = create(admin(), intent, "휴가는 어떻게 쓰나요?");

        mockMvc.perform(post("/api/admin/intents/" + intent + "/examples")
                        .session(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"question":"다른 질문"}"""))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/admin/examples/" + created.id())
                        .session(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"active":false,"version":%d}""".formatted(created.version())))
                .andExpect(status().isForbidden());
    }

    // =====================================================
    // NLP05 등록
    // =====================================================

    @Test
    @DisplayName("관리자는 예시를 등록한다. 색인에도 보낸다")
    void 예시를_등록한다() throws Exception {
        Long intent = insertIntent("INT-1", true);

        MvcResult result = postExample(admin(), intent, "휴가는 어떻게 쓰나요?")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.intentId").value(String.valueOf(intent)))
                .andExpect(jsonPath("$.question").value("휴가는 어떻게 쓰나요?"))
                .andExpect(jsonPath("$.active").value(true))
                .andReturn();

        String id = JsonPath.read(
                result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.id");
        ArgumentCaptor<ExampleIndexEntry> captor = ArgumentCaptor.forClass(ExampleIndexEntry.class);
        verify(nlpKnowledgeClient).syncExample(captor.capture());
        assertThat(captor.getValue().id()).isEqualTo(Long.valueOf(id));
        assertThat(captor.getValue().intentId()).isEqualTo(intent);
        assertThat(captor.getValue().businessId()).isEqualTo(businessId());
        assertThat(captor.getValue().question()).isEqualTo("휴가는 어떻게 쓰나요?");
        assertThat(captor.getValue().active()).isTrue();
        assertThat(auditCount("EXAMPLE_CREATE")).isEqualTo(1);
    }

    @Test
    @DisplayName("앞뒤 공백은 지우고 저장한다")
    void 앞뒤_공백을_지운다() throws Exception {
        Long intent = insertIntent("INT-1", true);

        postExample(admin(), intent, "  휴가는 어떻게 쓰나요?  ")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.question").value("휴가는 어떻게 쓰나요?"));
    }

    @Test
    @DisplayName("문장이 비었거나 1000자를 넘으면 422다")
    void 문장을_검사한다() throws Exception {
        Long intent = insertIntent("INT-1", true);
        MockHttpSession session = admin();

        postExample(session, intent, "").andExpect(status().isUnprocessableContent());
        postExample(session, intent, "   ").andExpect(status().isUnprocessableContent());
        postExample(session, intent, "가".repeat(1001))
                .andExpect(status().isUnprocessableContent());
        postExample(session, intent, "가".repeat(1000)).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("같은 의도에 같은 문장은 409다. 내려둔 예시와 같아도 중복이다")
    void 중복_문장은_409다() throws Exception {
        Long intent = insertIntent("INT-1", true);
        MockHttpSession session = admin();
        Created created = create(session, intent, "휴가는 어떻게 쓰나요?");

        postExample(session, intent, "휴가는 어떻게 쓰나요?")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("EXAMPLE_EXISTS"));
        // 앞뒤 공백만 다른 것도 같은 문장이다
        postExample(session, intent, " 휴가는 어떻게 쓰나요? ")
                .andExpect(status().isConflict());

        patchExample(session, created.id(), """
                {"active":false,"version":%d}""".formatted(created.version()))
                .andExpect(status().isOk());
        postExample(session, intent, "휴가는 어떻게 쓰나요?")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("EXAMPLE_EXISTS"));
    }

    @Test
    @DisplayName("다른 의도의 같은 문장, 대소문자나 안쪽 공백이 다른 문장은 허용한다")
    void 중복이_아닌_경우() throws Exception {
        Long first = insertIntent("INT-1", true);
        Long second = insertIntent("INT-2", true);
        MockHttpSession session = admin();
        create(session, first, "VPN 연결이 안 돼요");

        postExample(session, second, "VPN 연결이 안 돼요").andExpect(status().isCreated());
        postExample(session, first, "vpn 연결이 안 돼요").andExpect(status().isCreated());
        postExample(session, first, "VPN  연결이 안 돼요").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("내려둔 의도에는 붙일 수 없고, 없는 의도는 404, 형식이 틀리면 400이다")
    void 의도를_검사한다() throws Exception {
        Long off = insertIntent("OFF-1", false);
        MockHttpSession session = admin();

        postExample(session, off, "질문")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("intentId"))
                .andExpect(jsonPath("$.error.fields[0].code").value("INACTIVE"));
        postExample(session, 999999, "질문").andExpect(status().isNotFound());
        postExample(session, "abc", "질문")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
        verify(nlpKnowledgeClient, never()).syncExample(any());
        verify(nlpKnowledgeClient, never()).prepareExamples(any(), any());
    }

    // =====================================================
    // 예시 준비(NLP 검색용 활성 예시 전체)
    // =====================================================

    @Test
    @DisplayName("등록하면 그 사업의 활성 예시 전체를 NLP에 준비시킨다")
    void 등록하면_활성_예시_전체를_준비한다() throws Exception {
        Long intent = insertIntent("INT-1", true);
        MockHttpSession session = admin();
        create(session, intent, "질문 1");
        create(session, intent, "질문 2");

        verify(nlpKnowledgeClient, times(2)).prepareExamples(eq(businessId()), any());
        List<ExampleIndexEntry> prepared = lastPrepared();
        assertThat(prepared).extracting(ExampleIndexEntry::question)
                .containsExactly("질문 1", "질문 2");
        assertThat(prepared).allSatisfy(e -> {
            assertThat(e.active()).isTrue();
            assertThat(e.intentId()).isEqualTo(intent);
            assertThat(e.businessId()).isEqualTo(businessId());
        });
    }

    @Test
    @DisplayName("내려둔 예시, 내려둔 의도의 예시, 다른 사업의 예시는 준비 목록에 넣지 않는다")
    void 쓸_수_없는_예시는_준비_목록에서_뺀다() throws Exception {
        Long active = insertIntent("INT-1", true);
        Long off = insertIntent("OFF-1", false);
        insertExample(active, "기존 질문", true);
        insertExample(active, "내려둔 예시", false);
        insertExample(off, "내려둔 의도의 예시", true);

        jdbc.update("""
                INSERT INTO businesses (code, name, display_order, active)
                VALUES ('TBIZ2', '다른 사업', 2, true)""");
        jdbc.update("""
                INSERT INTO intents (business_id, intent_key, name, target_type,
                                     target_screen_path, active)
                VALUES ((SELECT id FROM businesses WHERE code = 'TBIZ2'), 'INT-D', '이름',
                        'SCREEN', '/tasks', true)""");
        Long other = jdbc.queryForObject(
                "SELECT id FROM intents WHERE intent_key = 'INT-D'", Long.class);
        insertExample(other, "다른 사업의 예시", true);

        create(admin(), active, "새 질문");

        assertThat(lastPrepared()).extracting(ExampleIndexEntry::question)
                .containsExactly("기존 질문", "새 질문");
    }

    @Test
    @DisplayName("예시를 내리면 그 문장을 뺀 목록으로 준비시킨다")
    void 예시를_내리면_목록에서_빠진다() throws Exception {
        Long intent = insertIntent("INT-1", true);
        MockHttpSession session = admin();
        Created first = create(session, intent, "질문 1");
        create(session, intent, "질문 2");

        patchExample(session, first.id(), """
                {"active":false,"version":%d}""".formatted(first.version()))
                .andExpect(status().isOk());

        verify(nlpKnowledgeClient, times(3)).prepareExamples(eq(businessId()), any());
        assertThat(lastPrepared()).extracting(ExampleIndexEntry::question)
                .containsExactly("질문 2");
    }

    // =====================================================
    // NLP04 목록
    // =====================================================

    @Test
    @DisplayName("목록은 비활성 예시를 포함하고 id 순으로 나눠 담는다")
    void 목록을_본다() throws Exception {
        Long intent = insertIntent("INT-1", true);
        MockHttpSession session = admin();
        Created first = create(session, intent, "질문 1");
        create(session, intent, "질문 2");
        create(session, intent, "질문 3");
        patchExample(session, first.id(), """
                {"active":false,"version":%d}""".formatted(first.version()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/intents/" + intent + "/examples")
                        .param("size", "2")
                        .session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].question").value("질문 1"))
                .andExpect(jsonPath("$.items[0].active").value(false));

        mockMvc.perform(get("/api/admin/intents/" + intent + "/examples")
                        .param("page", "2")
                        .param("size", "2")
                        .session(session))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].question").value("질문 3"));
    }

    @Test
    @DisplayName("목록에는 그 의도의 예시만 나오고 조건이 틀리면 400이나 404다")
    void 목록_조건을_검사한다() throws Exception {
        Long first = insertIntent("INT-1", true);
        Long second = insertIntent("INT-2", true);
        MockHttpSession session = admin();
        create(session, first, "첫째 의도 질문");
        create(session, second, "둘째 의도 질문");

        mockMvc.perform(get("/api/admin/intents/" + first + "/examples").session(session))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].question").value("첫째 의도 질문"));
        mockMvc.perform(get("/api/admin/intents/" + first + "/examples")
                        .param("size", "101")
                        .session(session))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
        mockMvc.perform(get("/api/admin/intents/" + first + "/examples")
                        .param("page", "0")
                        .session(session))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/intents/999999/examples").session(session))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/admin/intents/abc/examples").session(session))
                .andExpect(status().isBadRequest());
    }

    // =====================================================
    // NLP06 수정
    // =====================================================

    @Test
    @DisplayName("문장을 바꾸면 색인에 알리고 감사 기록에는 필드 이름만 남긴다")
    void 문장을_바꾼다() throws Exception {
        Long intent = insertIntent("INT-1", true);
        MockHttpSession session = admin();
        Created created = create(session, intent, "휴가는 어떻게 쓰나요?");

        patchExample(session, created.id(), """
                {"question":" 연차는 어떻게 쓰나요? ","version":%d}""".formatted(created.version()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.question").value("연차는 어떻게 쓰나요?"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.version").value(created.version() + 1));

        ArgumentCaptor<ExampleIndexEntry> captor = ArgumentCaptor.forClass(ExampleIndexEntry.class);
        verify(nlpKnowledgeClient, times(2)).syncExample(captor.capture());
        assertThat(captor.getValue().question()).isEqualTo("연차는 어떻게 쓰나요?");

        String fields = jdbc.queryForObject("""
                SELECT changes->>'fields' FROM audit_logs
                 WHERE action = 'EXAMPLE_UPDATE' AND target_id = ?""", String.class, created.id());
        assertThat(fields).isEqualTo("question");
    }

    @Test
    @DisplayName("다른 예시와 같은 문장으로는 바꿀 수 없다. 자기 문장을 다시 보내는 것은 괜찮다")
    void 수정에서_중복을_막는다() throws Exception {
        Long intent = insertIntent("INT-1", true);
        MockHttpSession session = admin();
        Created first = create(session, intent, "질문 1");
        create(session, intent, "질문 2");

        patchExample(session, first.id(), """
                {"question":"질문 2","version":%d}""".formatted(first.version()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("EXAMPLE_EXISTS"));
        patchExample(session, first.id(), """
                {"question":"질문 1","version":%d}""".formatted(first.version()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(first.version()));
    }

    @Test
    @DisplayName("바뀐 것이 없는 수정은 버전도 색인도 감사 기록도 건드리지 않는다")
    void 빈_수정은_아무것도_하지_않는다() throws Exception {
        Long intent = insertIntent("INT-1", true);
        MockHttpSession session = admin();
        Created created = create(session, intent, "질문 1");

        patchExample(session, created.id(), """
                {"question":"질문 1","active":true,"version":%d}""".formatted(created.version()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(created.version()));

        // 등록 때 한 번만 불렸다
        verify(nlpKnowledgeClient, times(1)).syncExample(any());
        verify(nlpKnowledgeClient, times(1)).prepareExamples(any(), any());
        assertThat(auditCount("EXAMPLE_UPDATE")).isZero();
    }

    @Test
    @DisplayName("내렸다가 다시 올리며 색인에 active를 알린다")
    void 활성_상태를_바꾼다() throws Exception {
        Long intent = insertIntent("INT-1", true);
        MockHttpSession session = admin();
        Created created = create(session, intent, "질문 1");

        patchExample(session, created.id(), """
                {"active":false,"version":%d}""".formatted(created.version()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        patchExample(session, created.id(), """
                {"active":true,"version":%d}""".formatted(created.version() + 1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));

        ArgumentCaptor<ExampleIndexEntry> captor = ArgumentCaptor.forClass(ExampleIndexEntry.class);
        verify(nlpKnowledgeClient, times(3)).syncExample(captor.capture());
        assertThat(captor.getAllValues()).extracting(ExampleIndexEntry::active)
                .containsExactly(true, false, true);
    }

    @Test
    @DisplayName("의도가 내려가 있어도 그 아래 예시는 수정할 수 있다")
    void 내려간_의도의_예시도_수정한다() throws Exception {
        Long intent = insertIntent("INT-1", true);
        MockHttpSession session = admin();
        Created created = create(session, intent, "질문 1");
        jdbc.update("UPDATE intents SET active = false WHERE id = ?", intent);
        reload();

        patchExample(session, created.id(), """
                {"active":false,"version":%d}""".formatted(created.version()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    @DisplayName("version이 다르면 409이고 없는 예시는 404, 경로 형식이 틀리면 400이다")
    void 낡은_version과_없는_예시() throws Exception {
        Long intent = insertIntent("INT-1", true);
        MockHttpSession session = admin();
        Created created = create(session, intent, "질문 1");

        patchExample(session, created.id(), """
                {"active":false,"version":%d}""".formatted(created.version() + 7))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("VERSION_CONFLICT"));
        patchExample(session, "999999", """
                {"active":false,"version":1}""")
                .andExpect(status().isNotFound());
        patchExample(session, "abc", """
                {"active":false,"version":1}""")
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("공백만 보낸 문장, 길이 초과, version 누락, 모르는 필드는 422다")
    void 수정_요청을_검사한다() throws Exception {
        Long intent = insertIntent("INT-1", true);
        MockHttpSession session = admin();
        Created created = create(session, intent, "질문 1");

        patchExample(session, created.id(), """
                {"question":"   ","version":%d}""".formatted(created.version()))
                .andExpect(status().isUnprocessableContent());
        patchExample(session, created.id(), """
                {"question":"%s","version":%d}""".formatted("가".repeat(1001), created.version()))
                .andExpect(status().isUnprocessableContent());
        patchExample(session, created.id(), """
                {"active":false}""")
                .andExpect(status().isUnprocessableContent());
        // 의도는 바꿀 수 없다
        patchExample(session, created.id(), """
                {"intentId":"1","active":false,"version":%d}""".formatted(created.version()))
                .andExpect(status().isUnprocessableContent());

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT intent_id, question, active FROM intent_examples WHERE id = ?",
                Long.valueOf(created.id()));
        assertThat(((Number) row.get("intent_id")).longValue()).isEqualTo(intent);
        assertThat(row.get("question")).isEqualTo("질문 1");
        assertThat(row.get("active")).isEqualTo(true);
    }
}