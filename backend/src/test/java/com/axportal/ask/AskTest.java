package com.axportal.ask;

import com.axportal.ask.NlpSearchClient.IntentHit;
import com.axportal.ask.NlpSearchClient.NlpSearchException;
import com.axportal.ask.NlpSearchClient.PassageHit;
import com.axportal.ask.NlpSearchClient.SearchResult;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ASK01~ASK03 물어보기.
 *
 * NLP 검색은 목으로 바꾼다. 점수와 후보를 테스트가 정해서 분기를 하나씩 본다.
 * 목에 아무것도 정하지 않으면 null이 돌아와 503이 되므로, 각 테스트가 결과를 정한다.
 */
@SpringBootTest(properties = {
        "app.auth.mode=demo",
        // 점수 기준은 이 테스트가 고정한다. 셸의 환경변수(ASK_*)가 남아 있어도 결과가 바뀌지 않는다.
        "app.ask.direct-answers-enabled=true",
        "app.ask.candidate-threshold=0.4",
        "app.ask.passage-threshold=0.4"
})
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class AskTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired AskService askService;
    @MockitoBean NlpSearchClient nlpSearchClient;

    private void flush() {
        em.flush();
    }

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

    private MockHttpSession user() throws Exception {
        return login("t-active@example.com", "테스트활성1");
    }

    private MockHttpSession otherUser() throws Exception {
        return login("t-lead1@example.com", "테스트리더1");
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

    private Long insertQa(Long businessId, String key, String answer, Long documentId,
                          Integer page, boolean active) {
        jdbc.update("""
                INSERT INTO qa_items (business_id, qa_key, question, answer, document_id,
                                      page_no, active)
                VALUES (?, ?, '질문', ?, ?, ?, ?)""",
                businessId, key, answer, documentId, page, active);
        return jdbc.queryForObject(
                "SELECT id FROM qa_items WHERE business_id = ? AND qa_key = ?",
                Long.class, businessId, key);
    }

    private Long indexDocument(Long documentId, int fileVersion, String excerpt) {
        Long indexVersionId = jdbc.queryForObject("""
                INSERT INTO document_index_versions
                    (document_id, file_version, embedding_model, embedding_model_revision,
                     embedding_dim, chunk_count, page_count, completed_at)
                VALUES (?, ?, 'test', 'test', 384, 1, 3, now())
                RETURNING id
                """, Long.class, documentId, fileVersion);
        jdbc.update("""
                INSERT INTO document_chunks
                    (index_version_id, document_id, page_no, chunk_no, excerpt,
                     start_offset, end_offset, token_count, embedding)
                VALUES (?, ?, 3, 1, ?, 0, 1, 1, CAST(? AS vector))
                """, indexVersionId, documentId, excerpt,
                "[1," + "0,".repeat(382) + "0]");
        jdbc.update("""
                UPDATE documents SET current_index_version_id = ?, file_version = ? WHERE id = ?
                """, indexVersionId, fileVersion, documentId);
        return indexVersionId;
    }

    private Long insertScreenIntent(Long businessId, String key, String name, boolean active) {
        jdbc.update("""
                INSERT INTO intents (business_id, intent_key, name, target_type,
                                     target_screen_path, active)
                VALUES (?, ?, ?, 'SCREEN', '/tasks', ?)""", businessId, key, name, active);
        return intentId(businessId, key);
    }

    private Long insertQaIntent(Long businessId, String key, Long qaId, boolean active) {
        jdbc.update("""
                INSERT INTO intents (business_id, intent_key, name, target_type,
                                     target_qa_id, active)
                VALUES (?, ?, '질문 의도', 'QA', ?, ?)""", businessId, key, qaId, active);
        return intentId(businessId, key);
    }

    private Long insertDocIntent(Long businessId, String key, Long documentId) {
        jdbc.update("""
                INSERT INTO intents (business_id, intent_key, name, target_type,
                                     target_document_id)
                VALUES (?, ?, '문서 의도', 'DOC', ?)""", businessId, key, documentId);
        return intentId(businessId, key);
    }

    private Long intentId(Long businessId, String key) {
        return jdbc.queryForObject(
                "SELECT id FROM intents WHERE business_id = ? AND intent_key = ?",
                Long.class, businessId, key);
    }

    /**
     * 검색 결과를 정한다. doReturn으로 정하는 이유는 같은 테스트에서 예외를 던지게 해 둔 뒤
     * 다시 정할 때 given(mock.search())가 이전 설정을 실행해 버리기 때문이다.
     */
    private void willReturn(List<IntentHit> intents, List<PassageHit> passages) {
        doReturn(new SearchResult(intents, passages, "model-1", "content-1"))
                .when(nlpSearchClient).search(any());
    }

    private ResultActions ask(MockHttpSession session, Object businessId, String question)
            throws Exception {
        return mockMvc.perform(post("/api/ask")
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"businessId":"%s","question":"%s"}""".formatted(businessId, question))
                .with(csrf()));
    }

    private ResultActions evaluate(MockHttpSession session, String question) throws Exception {
        return mockMvc.perform(post("/api/admin/ask-evaluation")
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"businessId":"%s","question":"%s"}""".formatted(businessId(), question))
                .with(csrf()));
    }

    @Test
    void 평가는_관리자만_실행하고_질문_로그를_만들지_않는다() throws Exception {
        Long intent = insertScreenIntent(businessId(), "EVAL-SCREEN", "평가용 업무 화면", true);
        willReturn(List.of(new IntentHit(intent, 0.85)), List.of());
        MockHttpSession admin = login("t-admin@example.com", "테스트관리자");
        evaluate(user(), "할 일을 보고 싶어요").andExpect(status().isForbidden());
        evaluate(admin, "연락처 010-1234-5678")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.privacyWarning").value(true))
                .andExpect(jsonPath("$.rankedIntents").isEmpty());
        evaluate(admin, "할 일을 보고 싶어요")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.privacyWarning").value(false))
                .andExpect(jsonPath("$.rankedIntents[0].intentKey").value("EVAL-SCREEN"))
                .andExpect(jsonPath("$.rankedIntents[0].resultType").value("SCREEN"))
                .andExpect(jsonPath("$.thresholds.answerThreshold").value(0.8));
        verify(nlpSearchClient, times(1)).search(any());
        assertThat(logCount()).isZero();
    }

    @Test
    void 평가에서_NLP의_개인정보_거부도_경고로_집계한다() throws Exception {
        given(nlpSearchClient.search(any()))
                .willThrow(new ApiException(ErrorCode.PERSONAL_DATA_DETECTED));

        evaluate(login("t-admin@example.com", "테스트관리자"), "평가용 질문")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.privacyWarning").value(true))
                .andExpect(jsonPath("$.rankedIntents").isEmpty());
        assertThat(logCount()).isZero();
    }

    @Test
    void 관리자가_저장한_기준값을_실제_질문과_평가에_적용하고_충돌을_거절한다() throws Exception {
        Long intent = insertScreenIntent(businessId(), "THRESHOLD-SCREEN", "기준값 검수 화면", true);
        willReturn(List.of(new IntentHit(intent, 0.85)), List.of());
        MockHttpSession admin = login("t-admin@example.com", "테스트관리자");
        MockHttpSession employee = user();
        String path = "/api/admin/ask-evaluation/threshold";

        mockMvc.perform(get(path).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answerThreshold").value(0.8))
                .andExpect(jsonPath("$.version").value(0));
        mockMvc.perform(get(path).session(employee)).andExpect(status().isForbidden());
        saveThreshold(employee, "0.9", 0).andExpect(status().isForbidden());
        saveThreshold(admin, "1.1", 0).andExpect(status().isUnprocessableContent());

        ask(employee, businessId(), "업무 화면을 보여 주세요")
                .andExpect(jsonPath("$.resultType").value("SCREEN"));
        saveThreshold(admin, "0.9", 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
        ask(employee, businessId(), "업무 화면을 보여 주세요")
                .andExpect(jsonPath("$.resultType").value("CANDIDATES"));
        evaluate(admin, "업무 화면을 보여 주세요")
                .andExpect(jsonPath("$.thresholds.answerThreshold").value(0.9));

        saveThreshold(admin, "0.7", 0).andExpect(status().isConflict());
        saveThreshold(admin, "0.7", 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2));
        ask(employee, businessId(), "업무 화면을 보여 주세요")
                .andExpect(jsonPath("$.resultType").value("SCREEN"));
        assertThat(logCount()).isEqualTo(3);
    }

    private ResultActions saveThreshold(MockHttpSession session, String threshold, int version) throws Exception {
        return mockMvc.perform(put("/api/admin/ask-evaluation/threshold")
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"answerThreshold\":%s,\"version\":%s}".formatted(threshold, version))
                .with(csrf()));
    }

    private String askOk(MockHttpSession session, String question) throws Exception {
        MvcResult result = ask(session, businessId(), question)
                .andExpect(status().isOk())
                .andReturn();
        return JsonPath.read(
                result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.logId");
    }

    private ResultActions select(MockHttpSession session, Object logId, Object intentId)
            throws Exception {
        return mockMvc.perform(post("/api/ask/" + logId + "/selection")
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"intentId":"%s"}""".formatted(intentId))
                .with(csrf()));
    }

    private ResultActions noAnswer(MockHttpSession session, Object logId) throws Exception {
        return mockMvc.perform(post("/api/ask/" + logId + "/no-answer")
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .with(csrf()));
    }

    private Long logCount() {
        flush();
        return jdbc.queryForObject("SELECT count(*) FROM question_logs", Long.class);
    }

    @Test
    void 시행일_이전판과_예정판은_검색에서_빠지고_사용자는_이전판을_열람할_수_있다() throws Exception {
        Long business = businessId();
        Long previous = insertDocument(business, "이전 운영안", true);
        Long current = insertDocument(business, "현재 운영안", true);
        Long future = insertDocument(business, "다음 운영안", true);
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        jdbc.update("UPDATE documents SET effective_date = ? WHERE id = ?", today.minusDays(1), previous);
        jdbc.update("UPDATE documents SET effective_date = ? WHERE id = ?", today, current);
        jdbc.update("UPDATE documents SET effective_date = ? WHERE id = ?", today.plusDays(1), future);
        Long oldIndex = indexDocument(previous, 1, "이전 판 원문");
        Long currentIndex = indexDocument(current, 1, "현재 판 원문");
        indexDocument(future, 1, "미래 판 원문");
        Long oldQa = insertQa(business, "QA-PREVIOUS", "이전 판 답변", previous, 3, true);
        Long oldIntent = insertQaIntent(business, "OLD-EDITION", oldQa, true);
        Long currentIntent = insertDocIntent(business, "CURRENT-EDITION", current);

        mockMvc.perform(put("/api/admin/document-editions")
                        .session(login("t-admin@example.com", "테스트관리자")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessId":"%s","key":"operations","name":"운영안",
                                 "documentIds":["%s","%s","%s"],"version":0}
                                """.formatted(business, previous, current, future)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.editions[0].state").value("FUTURE"))
                .andExpect(jsonPath("$.editions[1].state").value("CURRENT"))
                .andExpect(jsonPath("$.editions[2].state").value("PREVIOUS"));

        MockHttpSession session = user();
        mockMvc.perform(get("/api/documents/" + previous).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.editionState").value("PREVIOUS"));
        willReturn(List.of(new IntentHit(oldIntent, 0.98), new IntentHit(currentIntent, 0.9)),
                List.of(new PassageHit(previous, 3, "이전 판 원문", 0.99, oldIndex, 1),
                        new PassageHit(current, 3, "현재 판 원문", 0.84, currentIndex, 1)));
        ask(session, business, "운영안 확인")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultType").value("DOCUMENTS"))
                .andExpect(jsonPath("$.citations[0].documentId").value(current.toString()))
                .andExpect(jsonPath("$.citations[0].excerpt").value("현재 판 원문"));
        verify(nlpSearchClient).search(argThat(request -> request.allowedDocumentIds().equals(List.of(current))));
    }

    @Test
    void 문서_후보를_선택하면_현재_색인의_검색_구절을_되살린다() throws Exception {
        Long businessId = businessId();
        Long document = insertDocument(businessId, "색인 문서", true);
        Long intent = insertDocIntent(businessId, "DOC-CITATION", document);
        Long index = indexDocument(document, 1, "문서의 세 번째 쪽 원문");
        willReturn(List.of(new IntentHit(intent, 0.7)),
                List.of(new PassageHit(document, 3, "문서의 세 번째 쪽 원문", 0.8, index, 1)));
        MockHttpSession session = user();
        String logId = askOk(session, "문서 규칙을 찾아줘");
        reload();

        select(session, logId, intent)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultType").value("DOCUMENTS"))
                .andExpect(jsonPath("$.citations[0].page").value(3))
                .andExpect(jsonPath("$.citations[0].excerpt").value("문서의 세 번째 쪽 원문"))
                .andExpect(jsonPath("$.citations[0].fileVersion").value(1));
    }

    @Test
    void 문서_교체_후_이전_색인의_구절을_후보_선택_결과에서_제외한다() throws Exception {
        Long businessId = businessId();
        Long document = insertDocument(businessId, "교체 문서", true);
        Long intent = insertDocIntent(businessId, "DOC-REPLACED", document);
        Long firstIndex = indexDocument(document, 1, "교체 전 원문");
        willReturn(List.of(new IntentHit(intent, 0.7)),
                List.of(new PassageHit(document, 3, "교체 전 원문", 0.8, firstIndex, 1)));
        MockHttpSession session = user();
        String logId = askOk(session, "교체 문서를 찾아줘");
        indexDocument(document, 2, "교체 후 원문");
        reload();

        select(session, logId, intent)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.citations[0].page").value(1))
                .andExpect(jsonPath("$.citations[0].excerpt").value(""))
                .andExpect(jsonPath("$.citations[0].fileVersion").value(2));
    }

    // =====================================================
    // ASK01 권한과 입력
    // =====================================================

    @Test
    @DisplayName("로그인하지 않으면 401이다")
    void 로그인이_필요하다() throws Exception {
        mockMvc.perform(post("/api/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessId":"%s","question":"질문"}""".formatted(businessId()))
                        .with(csrf()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("CSRF 토큰이 없으면 세 API 모두 403이다")
    void csrf가_없으면_거부한다() throws Exception {
        MockHttpSession session = user();
        mockMvc.perform(post("/api/ask")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessId":"%s","question":"질문"}""".formatted(businessId())))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/ask/1/selection")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"intentId":"1"}"""))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/ask/1/no-answer")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("접근할 수 없는 사업이나 없는 사업에는 물을 수 없다")
    void 사업_접근을_검사한다() throws Exception {
        Long other = insertOtherBusiness();
        MockHttpSession session = user();

        ask(session, other, "질문").andExpect(status().isForbidden());
        ask(session, 999999, "질문").andExpect(status().isForbidden());
        verify(nlpSearchClient, never()).search(any());
        assertThat(logCount()).isZero();
    }

    @Test
    @DisplayName("질문이 비었거나 1000자를 넘거나 businessId 형식이 틀리면 422다")
    void 입력을_검사한다() throws Exception {
        MockHttpSession session = user();

        ask(session, businessId(), "").andExpect(status().isUnprocessableContent());
        ask(session, businessId(), "   ").andExpect(status().isUnprocessableContent());
        ask(session, businessId(), "가".repeat(1001))
                .andExpect(status().isUnprocessableContent());
        ask(session, "abc", "질문").andExpect(status().isUnprocessableContent());
        assertThat(logCount()).isZero();
    }

    @Test
    @DisplayName("개인정보 패턴이 있으면 422이고 NLP 호출은 없다")
    void 개인정보는_거절한다() throws Exception {
        MockHttpSession session = user();

        for (String question : List.of(
                "주민번호는 900101-1234567 입니다",
                "외국인등록번호 900101-5234567 입니다",
                "연락처 010-1234-5678 로 주세요",
                "메일은 someone@example.com 입니다",
                "카드 4111 1111 1111 1111 결제")) {
            ask(session, businessId(), question)
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("PERSONAL_DATA_DETECTED"))
                    .andExpect(jsonPath("$.error.fields[0].field").value("question"));
        }
        verify(nlpSearchClient, never()).search(any());
        // 답은 하지 않고, 가린 질문만 답 없음으로 남긴다. 5건 모두 기록된다
        assertThat(logCount()).isEqualTo(5L);
    }

    @Test
    @DisplayName("개인정보가 있는 질문은 가려서 답 없음으로 기록하고 원문은 남기지 않는다")
    void 개인정보_질문은_가려서_기록한다() throws Exception {
        MockHttpSession session = user();

        ask(session, businessId(), "연락처 010-1234-5678 로 주세요")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.code").value("PERSONAL_DATA_DETECTED"));

        assertThat(logCount()).isEqualTo(1L);
        var row = jdbc.queryForMap(
                "SELECT question, result_type, no_answer, no_answer_kind, status FROM question_logs");
        assertThat(row.get("question")).isEqualTo("연락처 " + "*".repeat(13) + " 로 주세요");
        assertThat(row.get("result_type")).isEqualTo("NO_EVIDENCE");
        assertThat(row.get("no_answer")).isEqualTo(true);
        assertThat(row.get("no_answer_kind")).isEqualTo("PRIVACY_REDACTED");
        assertThat(row.get("status")).isEqualTo("OPEN");
        verify(nlpSearchClient, never()).search(any());
    }

    @Test
    @DisplayName("전각 숫자와 +82 전화번호도 가려서 기록한다")
    void 전각과_국가번호도_가려서_기록한다() throws Exception {
        MockHttpSession session = user();

        for (String question : List.of(
                "연락처 ０１０－１２３４－５６７８ 입니다",
                "전화 +82 10-1234-5678 입니다")) {
            ask(session, businessId(), question)
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("PERSONAL_DATA_DETECTED"));
        }

        assertThat(logCount()).isEqualTo(2L);
        assertThat(jdbc.queryForList("SELECT question FROM question_logs", String.class))
                .allSatisfy(q -> assertThat(q).doesNotContainPattern("[0-9０-９]"));
    }

    @Test
    @DisplayName("숫자가 우연히 비슷한 질문은 막지 않는다")
    void 개인정보로_오인하지_않는다() throws Exception {
        willReturn(List.of(), List.of());

        // Luhn 검사에 맞지 않는 16자리, 생년월일이 아닌 13자리
        ask(user(), businessId(), "문서번호 1234 5678 9012 3456 찾아줘").andExpect(status().isOk());
        ask(user(), businessId(), "코드 9913321234567 찾아줘").andExpect(status().isOk());
    }

    // =====================================================
    // ASK01 분기
    // =====================================================

    @Test
    @DisplayName("결과가 없으면 NO_ANSWER이고 모든 키가 있다")
    void 결과가_없으면_답이_없다() throws Exception {
        willReturn(List.of(), List.of());

        MvcResult result = ask(user(), businessId(), "아무도 모르는 질문")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultType").value("NO_ANSWER"))
                .andExpect(jsonPath("$.confidence").value(0.0))
                .andExpect(jsonPath("$.intentId").doesNotExist())
                .andExpect(jsonPath("$.answer").doesNotExist())
                .andExpect(jsonPath("$.candidates.length()").value(0))
                .andExpect(jsonPath("$.citations.length()").value(0))
                .andExpect(jsonPath("$.screenPath").doesNotExist())
                .andReturn();

        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat((Object) JsonPath.read(body, "$")).asString()
                .contains("intentId", "answer", "screenPath");
        flush();
        var row = jdbc.queryForMap(
                "SELECT result_type, no_answer, status FROM question_logs WHERE id = ?",
                Long.valueOf(JsonPath.<String>read(body, "$.logId")));
        assertThat(row.get("result_type")).isEqualTo("NO_EVIDENCE");
        assertThat(row.get("no_answer")).isEqualTo(true);
        assertThat(row.get("status")).isEqualTo("OPEN");
    }

    @Test
    @DisplayName("점수가 높은 의도가 Q&A이면 ANSWER이고 지금의 답변과 근거를 준다")
    void qa_의도로_답한다() throws Exception {
        Long document = insertDocument(businessId(), "휴가지침", true);
        Long qa = insertQa(businessId(), "QA-1", "연차는 인사팀에 신청합니다.", document, 2, true);
        Long intent = insertQaIntent(businessId(), "INT-1", qa, true);
        willReturn(List.of(new IntentHit(intent, 0.91234)),
                List.of(new PassageHit(document, 2, "연차 신청 절차", 0.7)));

        MvcResult result = ask(user(), businessId(), "연차 어떻게 써요?")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resultType").value("ANSWER"))
                .andExpect(jsonPath("$.confidence").value(0.9123))
                .andExpect(jsonPath("$.intentId").value(String.valueOf(intent)))
                .andExpect(jsonPath("$.answer.qaId").value(String.valueOf(qa)))
                .andExpect(jsonPath("$.answer.text").value("연차는 인사팀에 신청합니다."))
                .andExpect(jsonPath("$.candidates.length()").value(0))
                .andExpect(jsonPath("$.citations.length()").value(1))
                .andExpect(jsonPath("$.citations[0].documentId").value(String.valueOf(document)))
                .andExpect(jsonPath("$.citations[0].title").value("휴가지침"))
                .andExpect(jsonPath("$.citations[0].page").value(2))
                .andExpect(jsonPath("$.citations[0].excerpt").value("연차 신청 절차"))
                .andReturn();

        flush();
        String logId = JsonPath.read(
                result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.logId");
        var row = jdbc.queryForMap("SELECT * FROM question_logs WHERE id = ?",
                Long.valueOf(logId));
        assertThat(row.get("result_type")).isEqualTo("QA_ANSWER");
        assertThat(((Number) row.get("intent_id")).longValue()).isEqualTo(intent);
        assertThat(row.get("question")).isEqualTo("연차 어떻게 써요?");
        assertThat(row.get("model_version")).isEqualTo("model-1");
        assertThat(row.get("content_version")).isEqualTo("content-1");
        assertThat(row.get("no_answer")).isEqualTo(false);
        assertThat(row.get("status")).isEqualTo("OPEN");
    }

    @Test
    @DisplayName("Q&A의 근거 문서가 내려가 있으면 답은 주고 근거만 뺀다")
    void 근거_문서가_내려가_있으면_근거만_뺀다() throws Exception {
        Long document = insertDocument(businessId(), "휴가지침", false);
        Long qa = insertQa(businessId(), "QA-1", "답변", document, 1, true);
        Long intent = insertQaIntent(businessId(), "INT-1", qa, true);
        willReturn(List.of(new IntentHit(intent, 0.9)), List.of());

        ask(user(), businessId(), "질문")
                .andExpect(jsonPath("$.resultType").value("ANSWER"))
                .andExpect(jsonPath("$.answer.text").value("답변"))
                .andExpect(jsonPath("$.citations.length()").value(0));
    }

    @Test
    @DisplayName("점수가 높은 의도가 문서이면 DOCUMENTS이고 그 문서의 구절을 준다")
    void 문서_의도로_답한다() throws Exception {
        Long document = insertDocument(businessId(), "보안지침", true);
        Long other = insertDocument(businessId(), "다른지침", true);
        Long intent = insertDocIntent(businessId(), "INT-1", document);
        willReturn(List.of(new IntentHit(intent, 0.85)), List.of(
                new PassageHit(document, 3, "보안 구절", 0.8),
                new PassageHit(other, 1, "관계없는 구절", 0.9)));

        ask(user(), businessId(), "보안 규정이 뭐예요?")
                .andExpect(jsonPath("$.resultType").value("DOCUMENTS"))
                .andExpect(jsonPath("$.intentId").value(String.valueOf(intent)))
                .andExpect(jsonPath("$.answer").doesNotExist())
                .andExpect(jsonPath("$.citations.length()").value(1))
                .andExpect(jsonPath("$.citations[0].documentId").value(String.valueOf(document)))
                .andExpect(jsonPath("$.citations[0].page").value(3));
    }

    @Test
    @DisplayName("검색이 문서 구절을 주지 않아도 문서 의도는 문서의 첫 쪽을 가리킨다")
    void 구절이_없으면_첫_쪽을_가리킨다() throws Exception {
        Long document = insertDocument(businessId(), "보안지침", true);
        Long intent = insertDocIntent(businessId(), "INT-1", document);
        willReturn(List.of(new IntentHit(intent, 0.85)), List.of());

        ask(user(), businessId(), "보안 규정")
                .andExpect(jsonPath("$.resultType").value("DOCUMENTS"))
                .andExpect(jsonPath("$.citations[0].documentId").value(String.valueOf(document)))
                .andExpect(jsonPath("$.citations[0].page").value(1))
                .andExpect(jsonPath("$.citations[0].excerpt").value(""));
    }

    @Test
    @DisplayName("점수가 높은 의도가 화면이면 SCREEN이고 내부 경로를 준다")
    void 화면_의도로_답한다() throws Exception {
        Long intent = insertScreenIntent(businessId(), "INT-1", "할 일 화면", true);
        willReturn(List.of(new IntentHit(intent, 0.95)), List.of());

        ask(user(), businessId(), "할 일은 어디서 봐요?")
                .andExpect(jsonPath("$.resultType").value("SCREEN"))
                .andExpect(jsonPath("$.screenPath").value("/tasks"))
                .andExpect(jsonPath("$.answer").doesNotExist())
                .andExpect(jsonPath("$.citations.length()").value(0));
    }

    @Test
    @DisplayName("점수가 애매하면 CANDIDATES이고 후보는 최대 3개, 이름은 지금의 값이다")
    void 애매하면_후보를_준다() throws Exception {
        Long a = insertScreenIntent(businessId(), "INT-A", "가 화면", true);
        Long b = insertScreenIntent(businessId(), "INT-B", "나 화면", true);
        Long c = insertScreenIntent(businessId(), "INT-C", "다 화면", true);
        Long d = insertScreenIntent(businessId(), "INT-D", "라 화면", true);
        willReturn(List.of(
                new IntentHit(c, 0.5),
                new IntentHit(a, 0.7),
                new IntentHit(d, 0.45),
                new IntentHit(b, 0.6)), List.of());

        MvcResult result = ask(user(), businessId(), "애매한 질문")
                .andExpect(jsonPath("$.resultType").value("CANDIDATES"))
                .andExpect(jsonPath("$.confidence").value(0.7))
                .andExpect(jsonPath("$.intentId").doesNotExist())
                .andExpect(jsonPath("$.candidates.length()").value(3))
                .andExpect(jsonPath("$.candidates[0].intentId").value(String.valueOf(a)))
                .andExpect(jsonPath("$.candidates[0].name").value("가 화면"))
                .andExpect(jsonPath("$.candidates[1].intentId").value(String.valueOf(b)))
                .andExpect(jsonPath("$.candidates[2].intentId").value(String.valueOf(c)))
                .andReturn();

        flush();
        Long logId = Long.valueOf(JsonPath.<String>read(
                result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.logId"));
        List<Long> saved = jdbc.queryForList("""
                SELECT intent_id FROM question_log_candidates
                 WHERE question_log_id = ? ORDER BY rank_no""", Long.class, logId);
        assertThat(saved).containsExactly(a, b, c);
        assertThat(jdbc.queryForObject("SELECT intent_id FROM question_logs WHERE id = ?",
                Long.class, logId)).isNull();
    }

    @Test
    @DisplayName("내려간 의도, 내려간 대상, 다른 사업의 의도는 후보에서 뺀다")
    void 쓸_수_없는_의도는_뺀다() throws Exception {
        Long other = insertOtherBusiness();
        Long off = insertScreenIntent(businessId(), "INT-OFF", "내려간 의도", false);
        Long offQa = insertQa(businessId(), "QA-OFF", "답", null, null, false);
        Long qaIntent = insertQaIntent(businessId(), "INT-QA", offQa, true);
        Long foreign = insertScreenIntent(other, "INT-F", "남의 의도", true);
        Long good = insertScreenIntent(businessId(), "INT-OK", "쓸 수 있는 의도", true);
        willReturn(List.of(
                new IntentHit(off, 0.99),
                new IntentHit(qaIntent, 0.98),
                new IntentHit(foreign, 0.97),
                new IntentHit(good, 0.6),
                new IntentHit(999999L, 0.95)), List.of());

        ask(user(), businessId(), "질문")
                .andExpect(jsonPath("$.resultType").value("CANDIDATES"))
                .andExpect(jsonPath("$.candidates.length()").value(1))
                .andExpect(jsonPath("$.candidates[0].intentId").value(String.valueOf(good)));
    }

    @Test
    @DisplayName("의도가 없고 문서 구절만 있으면 DOCUMENTS이고 남의 사업·내려간 문서는 뺀다")
    void 문서_구절만_있으면_문서를_준다() throws Exception {
        Long other = insertOtherBusiness();
        Long good = insertDocument(businessId(), "좋은문서", true);
        Long off = insertDocument(businessId(), "내려간문서", false);
        Long foreign = insertDocument(other, "남의문서", true);
        willReturn(List.of(), List.of(
                new PassageHit(foreign, 1, "남의 구절", 0.99),
                new PassageHit(off, 1, "내려간 구절", 0.98),
                new PassageHit(good, 4, "  좋은 구절  ", 0.6)));

        ask(user(), businessId(), "질문")
                .andExpect(jsonPath("$.resultType").value("DOCUMENTS"))
                .andExpect(jsonPath("$.confidence").value(0.6))
                .andExpect(jsonPath("$.intentId").doesNotExist())
                .andExpect(jsonPath("$.citations.length()").value(1))
                .andExpect(jsonPath("$.citations[0].documentId").value(String.valueOf(good)))
                .andExpect(jsonPath("$.citations[0].page").value(4))
                .andExpect(jsonPath("$.citations[0].excerpt").value("좋은 구절"));
    }

    @Test
    @DisplayName("점수가 후보 기준에 못 미치고 문서도 없으면 NO_ANSWER다")
    void 점수가_낮으면_답이_없다() throws Exception {
        Long intent = insertScreenIntent(businessId(), "INT-1", "의도", true);
        willReturn(List.of(new IntentHit(intent, 0.1)), List.of());

        ask(user(), businessId(), "질문")
                .andExpect(jsonPath("$.resultType").value("NO_ANSWER"));
    }

    @Test
    @DisplayName("문서 구절도 점수 기준이 있다. 기준에 못 미치면 NO_ANSWER, 같으면 DOCUMENTS다")
    void 문서_구절도_점수_기준이_있다() throws Exception {
        Long document = insertDocument(businessId(), "기준문서", true);
        MockHttpSession session = user();

        willReturn(List.of(), List.of(new PassageHit(document, 1, "낮은 구절", 0.3999)));
        ask(session, businessId(), "질문 1")
                .andExpect(jsonPath("$.resultType").value("NO_ANSWER"))
                .andExpect(jsonPath("$.citations.length()").value(0));

        willReturn(List.of(), List.of(new PassageHit(document, 1, "기준 구절", 0.4)));
        ask(session, businessId(), "질문 2")
                .andExpect(jsonPath("$.resultType").value("DOCUMENTS"))
                .andExpect(jsonPath("$.citations.length()").value(1));
    }

    @Test
    @DisplayName("점수가 기준과 같으면 위 단계로 간다. 바로 답 0.8, 후보 0.4")
    void 기준_점수는_포함한다() throws Exception {
        Long intent = insertScreenIntent(businessId(), "INT-1", "의도", true);
        MockHttpSession session = user();

        willReturn(List.of(new IntentHit(intent, 0.8)), List.of());
        ask(session, businessId(), "질문 1")
                .andExpect(jsonPath("$.resultType").value("SCREEN"));

        willReturn(List.of(new IntentHit(intent, 0.7999)), List.of());
        ask(session, businessId(), "질문 2")
                .andExpect(jsonPath("$.resultType").value("CANDIDATES"));

        willReturn(List.of(new IntentHit(intent, 0.4)), List.of());
        ask(session, businessId(), "질문 3")
                .andExpect(jsonPath("$.resultType").value("CANDIDATES"));

        willReturn(List.of(new IntentHit(intent, 0.3999)), List.of());
        ask(session, businessId(), "질문 4")
                .andExpect(jsonPath("$.resultType").value("NO_ANSWER"));
    }

    @Test
    @DisplayName("바로 답변을 끄면 점수가 높아도 후보로 보여 준다. 후보를 고르면 대상이 나온다")
    void 바로_답변을_끄면_후보로_간다() throws Exception {
        Long intent = insertScreenIntent(businessId(), "INT-1", "의도", true);
        MockHttpSession session = user();
        willReturn(List.of(new IntentHit(intent, 0.95)), List.of());

        ReflectionTestUtils.setField(askService, "directAnswersEnabled", false);
        try {
            MvcResult result = ask(session, businessId(), "질문")
                    .andExpect(jsonPath("$.resultType").value("CANDIDATES"))
                    .andExpect(jsonPath("$.intentId").doesNotExist())
                    .andExpect(jsonPath("$.candidates.length()").value(1))
                    .andExpect(jsonPath("$.candidates[0].intentId")
                            .value(String.valueOf(intent)))
                    .andReturn();

            String logId = JsonPath.read(
                    result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.logId");
            select(session, logId, intent)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.resultType").value("SCREEN"));
        } finally {
            ReflectionTestUtils.setField(askService, "directAnswersEnabled", true);
        }
    }

    @Test
    @DisplayName("질문 기록에는 질문한 사람과 사업이 남는다")
    void 질문한_사람과_사업을_기록한다() throws Exception {
        willReturn(List.of(), List.of());
        String logId = askOk(user(), "기록 확인");
        flush();

        var row = jdbc.queryForMap("SELECT user_id, business_id FROM question_logs WHERE id = ?",
                Long.valueOf(logId));
        assertThat(((Number) row.get("user_id")).longValue()).isEqualTo(
                jdbc.queryForObject("SELECT id FROM users WHERE email = 't-active@example.com'",
                        Long.class));
        assertThat(((Number) row.get("business_id")).longValue()).isEqualTo(businessId());
    }

    @Test
    @DisplayName("문서 구절은 500자까지만 내보내고 쪽 번호가 1보다 작은 구절은 뺀다")
    void 구절을_다듬는다() throws Exception {
        Long document = insertDocument(businessId(), "긴문서", true);
        willReturn(List.of(), List.of(
                new PassageHit(document, 0, "쪽 번호가 잘못된 구절", 0.9),
                new PassageHit(document, 2, "가".repeat(600), 0.5)));

        ask(user(), businessId(), "질문")
                .andExpect(jsonPath("$.citations.length()").value(1))
                .andExpect(jsonPath("$.citations[0].page").value(2))
                .andExpect(jsonPath("$.citations[0].excerpt").value("가".repeat(500)));
    }

    @Test
    @DisplayName("NLP에 닿지 못하거나 점수가 0~1을 벗어나면 503이고 로그를 남기지 않는다")
    void 검색_실패는_503이다() throws Exception {
        MockHttpSession session = user();

        given(nlpSearchClient.search(any()))
                .willThrow(new NlpSearchException("닿지 못했습니다.", null));
        ask(session, businessId(), "질문")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("SERVICE_UNAVAILABLE"));

        Long intent = insertScreenIntent(businessId(), "INT-1", "의도", true);
        willReturn(List.of(new IntentHit(intent, 1.5)), List.of());
        ask(session, businessId(), "질문").andExpect(status().isServiceUnavailable());

        willReturn(List.of(), List.of(new PassageHit(1L, 1, "구절", -0.1)));
        ask(session, businessId(), "질문").andExpect(status().isServiceUnavailable());

        assertThat(logCount()).isZero();
    }

    // =====================================================
    // ASK02
    // =====================================================

    /** 후보 두 개(화면 의도 a, Q&A 의도 b)를 보여 준 질문을 만든다. */
    private record Shown(String logId, Long first, Long second, Long qa) {
    }

    private Shown showCandidates(MockHttpSession session) throws Exception {
        Long first = insertScreenIntent(businessId(), "INT-A", "가 화면", true);
        Long qa = insertQa(businessId(), "QA-1", "연차는 인사팀에 신청합니다.", null, null, true);
        Long second = insertQaIntent(businessId(), "INT-B", qa, true);
        willReturn(List.of(new IntentHit(first, 0.7), new IntentHit(second, 0.6)), List.of());
        String logId = askOk(session, "애매한 질문");
        flush();
        return new Shown(logId, first, second, qa);
    }

    @Test
    @DisplayName("후보를 고르면 그 의도의 지금 답을 주고 선택을 기록한다")
    void 후보를_고른다() throws Exception {
        MockHttpSession session = user();
        Shown shown = showCandidates(session);

        select(session, shown.logId(), shown.second())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logId").value(shown.logId()))
                .andExpect(jsonPath("$.resultType").value("ANSWER"))
                .andExpect(jsonPath("$.confidence").value(0.6))
                .andExpect(jsonPath("$.intentId").value(String.valueOf(shown.second())))
                .andExpect(jsonPath("$.answer.qaId").value(String.valueOf(shown.qa())))
                .andExpect(jsonPath("$.answer.text").value("연차는 인사팀에 신청합니다."))
                .andExpect(jsonPath("$.candidates.length()").value(0));

        select(session, shown.logId(), shown.first()).andExpect(status().isConflict());
        flush();
        assertThat(jdbc.queryForObject(
                "SELECT selected_intent_id FROM question_logs WHERE id = ?",
                Long.class, Long.valueOf(shown.logId()))).isEqualTo(shown.second());
    }

    @Test
    @DisplayName("화면 후보를 고르면 SCREEN이다. 같은 후보를 다시 고르면 같은 결과다")
    void 같은_후보를_다시_고르면_같은_결과다() throws Exception {
        MockHttpSession session = user();
        Shown shown = showCandidates(session);

        for (int i = 0; i < 2; i++) {
            select(session, shown.logId(), shown.first())
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.resultType").value("SCREEN"))
                    .andExpect(jsonPath("$.screenPath").value("/tasks"));
        }
        assertThat(logCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("다른 후보로 바꾸면 ASK_ALREADY_HANDLED 409다")
    void 다른_후보로_바꿀_수_없다() throws Exception {
        MockHttpSession session = user();
        Shown shown = showCandidates(session);
        select(session, shown.logId(), shown.first()).andExpect(status().isOk());

        select(session, shown.logId(), shown.second())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ASK_ALREADY_HANDLED"));
    }

    @Test
    @DisplayName("제시하지 않은 후보나 후보가 없는 질문은 422다")
    void 후보가_아니면_거절한다() throws Exception {
        MockHttpSession session = user();
        Shown shown = showCandidates(session);
        Long stranger = insertScreenIntent(businessId(), "INT-X", "낯선 의도", true);

        select(session, shown.logId(), stranger)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("intentId"))
                .andExpect(jsonPath("$.error.fields[0].code").value("NOT_A_CANDIDATE"));

        willReturn(List.of(), List.of());
        String plain = askOk(session, "후보 없는 질문");
        select(session, plain, shown.first())
                .andExpect(status().isUnprocessableContent());
        select(session, shown.logId(), "abc").andExpect(status().isUnprocessableContent());
    }

    @Test
    @DisplayName("후보를 보여 준 뒤 의도나 대상이 내려갔으면 422 INACTIVE다")
    void 내려간_후보는_고를_수_없다() throws Exception {
        MockHttpSession session = user();
        Shown shown = showCandidates(session);
        jdbc.update("UPDATE qa_items SET active = false WHERE id = ?", shown.qa());
        reload();

        select(session, shown.logId(), shown.second())
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("INACTIVE"));
        flush();
        assertThat(jdbc.queryForObject(
                "SELECT selected_intent_id FROM question_logs WHERE id = ?",
                Long.class, Long.valueOf(shown.logId()))).isNull();
    }

    @Test
    @DisplayName("다른 사람의 질문과 없는 질문은 404이고 경로 형식이 틀리면 400이다")
    void 남의_질문에는_접근할_수_없다() throws Exception {
        MockHttpSession session = user();
        Shown shown = showCandidates(session);
        MockHttpSession stranger = otherUser();

        select(stranger, shown.logId(), shown.first()).andExpect(status().isNotFound());
        select(session, 999999, shown.first()).andExpect(status().isNotFound());
        select(session, "abc", shown.first())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
        flush();
        assertThat(jdbc.queryForObject(
                "SELECT selected_intent_id FROM question_logs WHERE id = ?",
                Long.class, Long.valueOf(shown.logId()))).isNull();
    }

    @Test
    @DisplayName("이미 답 없음으로 닫은 질문은 후보를 고를 수 없다")
    void 답_없음_뒤에는_고를_수_없다() throws Exception {
        MockHttpSession session = user();
        Shown shown = showCandidates(session);
        noAnswer(session, shown.logId()).andExpect(status().isOk());

        select(session, shown.logId(), shown.first())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ASK_ALREADY_HANDLED"));
    }

    // =====================================================
    // ASK03
    // =====================================================

    @Test
    @DisplayName("답 없음을 알리면 기록하고 되풀이해도 같은 결과이며 새 질문 기록은 없다")
    void 답_없음을_알린다() throws Exception {
        MockHttpSession session = user();
        Shown shown = showCandidates(session);

        for (int i = 0; i < 2; i++) {
            noAnswer(session, shown.logId())
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(shown.logId()))
                    .andExpect(jsonPath("$.noAnswer").value(true));
        }
        flush();
        assertThat(jdbc.queryForObject(
                "SELECT no_answer FROM question_logs WHERE id = ?",
                Boolean.class, Long.valueOf(shown.logId()))).isTrue();
        assertThat(jdbc.queryForObject(
                "SELECT status FROM question_logs WHERE id = ?",
                String.class, Long.valueOf(shown.logId()))).isEqualTo("OPEN");
        assertThat(logCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("선택 후 답 없음은 선택 이력과 별도로 한 번만 기록한다")
    void 선택_뒤에도_답_없음을_보낼_수_있다() throws Exception {
        MockHttpSession session = user();
        Shown shown = showCandidates(session);
        select(session, shown.logId(), shown.first()).andExpect(status().isOk());

        noAnswer(session, shown.logId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.feedbackKind").value("ANSWER_NOT_HELPFUL"));
        flush();
        var saved = jdbc.queryForMap("""
                SELECT selected_intent_id, result_type, no_answer, version
                FROM question_logs WHERE id = ?
                """, Long.valueOf(shown.logId()));
        assertThat(saved.get("selected_intent_id")).isEqualTo(shown.first());
        assertThat(saved.get("result_type")).isEqualTo("CANDIDATES");
        assertThat(saved.get("no_answer")).isEqualTo(true);
        noAnswer(session, shown.logId()).andExpect(status().isOk());
        select(session, shown.logId(), shown.first()).andExpect(status().isOk());
        flush();
        assertThat(jdbc.queryForObject("SELECT version FROM question_logs WHERE id = ?",
                Integer.class, Long.valueOf(shown.logId()))).isEqualTo(saved.get("version"));
    }

    @Test
    @DisplayName("답 없음도 다른 사람의 질문은 404이고 경로 형식이 틀리면 400이다")
    void 답_없음도_본인만_알릴_수_있다() throws Exception {
        MockHttpSession session = user();
        Shown shown = showCandidates(session);

        noAnswer(otherUser(), shown.logId()).andExpect(status().isNotFound());
        noAnswer(session, 999999).andExpect(status().isNotFound());
        noAnswer(session, "abc").andExpect(status().isBadRequest());
        flush();
        assertThat(jdbc.queryForObject(
                "SELECT no_answer FROM question_logs WHERE id = ?",
                Boolean.class, Long.valueOf(shown.logId()))).isFalse();
    }
}
