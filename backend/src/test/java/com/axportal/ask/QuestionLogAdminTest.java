package com.axportal.ask;

import jakarta.persistence.EntityManager;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * NLP10~NLP11 질문 기록 관리.
 *
 * 질문 기록은 테스트가 직접 넣는다. 만든 시각을 정해야 최신순을 볼 수 있다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class QuestionLogAdminTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;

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

    private MockHttpSession leader() throws Exception {
        return login("t-lead1@example.com", "테스트리더1");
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

    private Long insertIntent(Long businessId, String key, boolean active) {
        jdbc.update("""
                INSERT INTO intents (business_id, intent_key, name, target_type,
                                     target_screen_path, active)
                VALUES (?, ?, ?, 'SCREEN', '/tasks', ?)""", businessId, key, key, active);
        return jdbc.queryForObject(
                "SELECT id FROM intents WHERE business_id = ? AND intent_key = ?",
                Long.class, businessId, key);
    }

    /** 질문 문장은 테스트 안에서 겹치지 않게 쓴다. 그 문장으로 id를 찾는다. */
    private Long insertLog(Long businessId, String question, String resultType,
                           boolean noAnswer, String status, String resolution,
                           Long linkedIntentId, int daysAgo) {
        jdbc.update("""
                INSERT INTO question_logs
                    (business_id, user_id, question, result_type, no_answer, status,
                     resolution, linked_intent_id, created_at)
                VALUES (?, (SELECT id FROM users WHERE email = 't-active@example.com'),
                        ?, ?, ?, ?, ?, ?, now() - (? * interval '1 day'))""",
                businessId, question, resultType, noAnswer, status, resolution,
                linkedIntentId, daysAgo);
        return jdbc.queryForObject(
                "SELECT id FROM question_logs WHERE business_id = ? AND question = ?",
                Long.class, businessId, question);
    }

    private Long openLog(String question) {
        return insertLog(businessId(), question, "NO_EVIDENCE", true, "OPEN", null, null, 0);
    }

    private ResultActions list(MockHttpSession session, String query) throws Exception {
        return mockMvc.perform(get("/api/admin/question-logs?" + query).session(session));
    }

    private ResultActions patchLog(MockHttpSession session, Object id, String body)
            throws Exception {
        return mockMvc.perform(patch("/api/admin/question-logs/" + id)
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(csrf()));
    }

    private String auditFields(Long logId) {
        return jdbc.queryForObject("""
                SELECT changes ->> 'fields' FROM audit_logs
                 WHERE action = 'QUESTION_LOG_UPDATE' AND target_id = ?""",
                String.class, String.valueOf(logId));
    }

    private Long auditCount(Long logId) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs
                 WHERE action = 'QUESTION_LOG_UPDATE' AND target_id = ?""",
                Long.class, String.valueOf(logId));
    }

    private String dbString(String column, Long logId) {
        return jdbc.queryForObject(
                "SELECT " + column + " FROM question_logs WHERE id = ?", String.class, logId);
    }

    // =====================================================
    // 권한
    // =====================================================

    @Test
    @DisplayName("로그인하지 않으면 401이다")
    void 로그인이_필요하다() throws Exception {
        mockMvc.perform(get("/api/admin/question-logs?businessId=" + businessId()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("관리자가 아니면 목록과 처리가 모두 403이다")
    void 관리자만_쓸_수_있다() throws Exception {
        Long id = openLog("권한 확인");

        for (MockHttpSession session : new MockHttpSession[]{leader(), assignee()}) {
            list(session, "businessId=" + businessId()).andExpect(status().isForbidden());
            patchLog(session, id, """
                    {"status":"RESOLVED","version":1}""").andExpect(status().isForbidden());
        }
        assertThat(dbString("status", id)).isEqualTo("OPEN");
    }

    @Test
    @DisplayName("CSRF 토큰이 없으면 관리자라도 처리할 수 없다")
    void csrf가_없으면_거부한다() throws Exception {
        Long id = openLog("csrf 확인");

        mockMvc.perform(patch("/api/admin/question-logs/" + id)
                        .session(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"RESOLVED","version":1}"""))
                .andExpect(status().isForbidden());
        assertThat(dbString("status", id)).isEqualTo("OPEN");
    }

    // =====================================================
    // NLP10 목록
    // =====================================================

    @Test
    @DisplayName("목록은 최신순이고 결과 유형은 API 값, id는 문자열이다")
    void 최신순으로_준다() throws Exception {
        Long business = businessId();
        Long oldest = insertLog(business, "가장 오래된 질문", "QA_ANSWER", false, "OPEN", null, null, 3);
        insertLog(business, "가운데 질문", "DOCUMENT_EXCERPT", false, "OPEN", null, null, 2);
        Long newest = insertLog(business, "가장 최근 질문", "NO_EVIDENCE", true, "OPEN", null, null, 1);

        list(admin(), "businessId=" + business)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.items[0].id").value(String.valueOf(newest)))
                .andExpect(jsonPath("$.items[0].businessId").value(String.valueOf(business)))
                .andExpect(jsonPath("$.items[0].question").value("가장 최근 질문"))
                .andExpect(jsonPath("$.items[0].resultType").value("NO_ANSWER"))
                .andExpect(jsonPath("$.items[0].noAnswer").value(true))
                .andExpect(jsonPath("$.items[0].status").value("OPEN"))
                .andExpect(jsonPath("$.items[0].version").value(1))
                .andExpect(jsonPath("$.items[0].createdAt").exists())
                .andExpect(jsonPath("$.items[0].intentId").doesNotExist())
                .andExpect(jsonPath("$.items[0].resolution").doesNotExist())
                .andExpect(jsonPath("$.items[1].resultType").value("DOCUMENTS"))
                .andExpect(jsonPath("$.items[2].id").value(String.valueOf(oldest)))
                .andExpect(jsonPath("$.items[2].resultType").value("ANSWER"));
    }

    @Test
    @DisplayName("noAnswer와 status로 거를 수 있다")
    void 조건으로_거른다() throws Exception {
        Long business = businessId();
        insertLog(business, "답없음 열림", "NO_EVIDENCE", true, "OPEN", null, null, 4);
        insertLog(business, "답없음 처리", "NO_EVIDENCE", true, "RESOLVED", null, null, 3);
        insertLog(business, "답있음 열림", "QA_ANSWER", false, "OPEN", null, null, 2);
        insertLog(business, "답있음 처리", "QA_ANSWER", false, "RESOLVED", null, null, 1);
        MockHttpSession session = admin();

        list(session, "businessId=" + business + "&noAnswer=true")
                .andExpect(jsonPath("$.totalElements").value(2));
        list(session, "businessId=" + business + "&noAnswer=false")
                .andExpect(jsonPath("$.totalElements").value(2));
        list(session, "businessId=" + business + "&status=RESOLVED")
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].status").value("RESOLVED"));
        list(session, "businessId=" + business + "&noAnswer=true&status=OPEN")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].question").value("답없음 열림"));
    }

    @Test
    void 답_없음_모아보기는_자동_답_없음과_답_없음_기록을_함께_포함한다() throws Exception {
        Long business = businessId();
        insertLog(business, "자동 답 없음", "NO_EVIDENCE", false, "OPEN", null, null, 4);
        insertLog(business, "후보가 맞지 않음", "CANDIDATES", true, "OPEN", null, null, 3);
        insertLog(business, "일반 답변", "QA_ANSWER", false, "OPEN", null, null, 2);
        insertLog(business, "이미 처리", "NO_EVIDENCE", true, "RESOLVED", null, null, 1);

        list(admin(), "businessId=" + business + "&unansweredOnly=true&status=OPEN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].question").value("후보가 맞지 않음"))
                .andExpect(jsonPath("$.items[1].question").value("자동 답 없음"));
    }

    @Test
    void 질문_통계는_사업과_한국시간_기간_안에서_응답과_선택을_집계한다() throws Exception {
        Long business = businessId();
        Long otherBusiness = insertOtherBusiness();
        Long intent = insertIntent(business, "STATS-INTENT", true);
        Long candidate = insertLog(business, "후보 선택", "CANDIDATES", false, "OPEN", null, null, 0);
        Long direct = insertLog(business, "바로 답", "QA_ANSWER", false, "OPEN", null, null, 0);
        Long autoUnanswered = insertLog(business, "등록된 자료 없음", "NO_EVIDENCE", false, "OPEN", null, null, 0);
        Long reported = insertLog(business, "신고할 질문", "CANDIDATES", true, "OPEN", null, null, 0);
        Long nextDay = insertLog(business, "다음 날", "NO_EVIDENCE", false, "OPEN", null, null, 0);
        Long other = insertLog(otherBusiness, "다른 사업 질문", "NO_EVIDENCE", false, "OPEN", null, null, 0);
        jdbc.update("UPDATE question_logs SET selected_intent_id = ? WHERE id = ?", intent, candidate);
        jdbc.update("UPDATE question_logs SET intent_id = ? WHERE id = ?", intent, direct);
        jdbc.update("UPDATE question_logs SET question = '등록된 자료 없음' WHERE id = ?", reported);
        jdbc.update("""
                UPDATE question_logs SET created_at = TIMESTAMPTZ '2026-11-24 15:00:00+00'
                WHERE id IN (?, ?, ?, ?, ?)
                """, candidate, direct, autoUnanswered, reported, other);
        jdbc.update("""
                UPDATE question_logs SET created_at = TIMESTAMPTZ '2026-11-25 15:00:00+00' WHERE id = ?
                """, nextDay);
        String url = "/api/admin/question-statistics?businessId=" + business
                + "&from=2026-11-25&to=2026-11-25";

        mockMvc.perform(get(url).session(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questions").value(4))
                .andExpect(jsonPath("$.unanswered").value(2))
                .andExpect(jsonPath("$.candidatesShown").value(2))
                .andExpect(jsonPath("$.candidatesSelected").value(1))
                .andExpect(jsonPath("$.frequentIntents[0].intentId").value(String.valueOf(intent)))
                .andExpect(jsonPath("$.frequentIntents[0].questions").value(2))
                .andExpect(jsonPath("$.frequentUnanswered[0].question").value("등록된 자료 없음"))
                .andExpect(jsonPath("$.frequentUnanswered[0].questions").value(2));
        mockMvc.perform(get(url).session(assignee())).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("다른 사업의 기록은 나오지 않는다")
    void 사업_안의_기록만_준다() throws Exception {
        Long other = insertOtherBusiness();
        openLog("우리 사업 질문");
        insertLog(other, "남의 사업 질문", "NO_EVIDENCE", true, "OPEN", null, null, 0);

        list(admin(), "businessId=" + businessId())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].question").value("우리 사업 질문"));
    }

    @Test
    @DisplayName("page와 size로 나눠 담는다")
    void 나눠_담는다() throws Exception {
        Long business = businessId();
        for (int i = 1; i <= 3; i++) {
            insertLog(business, "질문 " + i, "NO_EVIDENCE", true, "OPEN", null, null, 4 - i);
        }

        list(admin(), "businessId=" + business + "&page=2&size=1")
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.items[0].question").value("질문 2"));
    }

    @Test
    @DisplayName("조건이 틀리면 400이고 없는 사업은 403이다")
    void 조회_조건을_검사한다() throws Exception {
        MockHttpSession session = admin();
        Long business = businessId();

        for (String query : new String[]{
                "businessId=abc",
                "businessId=" + business + "&page=0",
                "businessId=" + business + "&size=0",
                "businessId=" + business + "&size=101",
                "businessId=" + business + "&status=ABC",
                "businessId=" + business + "&noAnswer=maybe"}) {
            list(session, query)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
        }
        list(session, "businessId=999999").andExpect(status().isForbidden());
    }

    // =====================================================
    // NLP11 처리
    // =====================================================

    @Test
    @DisplayName("상태와 처리 내용과 연결 의도를 남기고 감사 기록에는 필드 이름만 남는다")
    void 처리를_남긴다() throws Exception {
        Long intent = insertIntent(businessId(), "INT-1", true);
        Long id = openLog("처리할 질문");

        patchLog(admin(), id, """
                {"status":"RESOLVED","resolution":"  연차 Q&A를 등록함  ",
                 "linkedIntentId":"%s","version":1}""".formatted(intent))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(String.valueOf(id)))
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.resolution").value("연차 Q&A를 등록함"))
                .andExpect(jsonPath("$.linkedIntentId").value(String.valueOf(intent)))
                .andExpect(jsonPath("$.version").value(2));

        assertThat(dbString("status", id)).isEqualTo("RESOLVED");
        assertThat(dbString("resolution", id)).isEqualTo("연차 Q&A를 등록함");
        assertThat(dbString("linked_intent_id", id)).isEqualTo(String.valueOf(intent));
        assertThat(auditFields(id)).isEqualTo("status,resolution,linkedIntentId");
        assertThat(jdbc.queryForObject("""
                SELECT target_type FROM audit_logs
                 WHERE action = 'QUESTION_LOG_UPDATE' AND target_id = ?""",
                String.class, String.valueOf(id))).isEqualTo("QUESTION_LOG");
    }

    @Test
    @DisplayName("보내지 않은 resolution과 linkedIntentId는 그대로 둔다")
    void 보내지_않은_필드는_그대로다() throws Exception {
        Long intent = insertIntent(businessId(), "INT-1", true);
        Long id = insertLog(businessId(), "처리된 질문", "NO_EVIDENCE", true,
                "RESOLVED", "이전 메모", intent, 0);

        patchLog(admin(), id, """
                {"status":"OPEN","version":1}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.resolution").value("이전 메모"))
                .andExpect(jsonPath("$.linkedIntentId").value(String.valueOf(intent)));
        assertThat(auditFields(id)).isEqualTo("status");
    }

    @Test
    @DisplayName("null을 보내면 resolution과 linkedIntentId를 비운다")
    void null이면_비운다() throws Exception {
        Long intent = insertIntent(businessId(), "INT-1", true);
        Long id = insertLog(businessId(), "비울 질문", "NO_EVIDENCE", true,
                "RESOLVED", "지울 메모", intent, 0);

        patchLog(admin(), id, """
                {"status":"RESOLVED","resolution":null,"linkedIntentId":null,"version":1}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resolution").doesNotExist())
                .andExpect(jsonPath("$.linkedIntentId").doesNotExist())
                .andExpect(jsonPath("$.version").value(2));
        assertThat(dbString("resolution", id)).isNull();
        assertThat(dbString("linked_intent_id", id)).isNull();
        assertThat(auditFields(id)).isEqualTo("resolution,linkedIntentId");
    }

    @Test
    @DisplayName("바뀐 것이 없는 수정은 버전도 감사 기록도 건드리지 않는다")
    void 바뀐_것이_없으면_건드리지_않는다() throws Exception {
        Long id = openLog("그대로인 질문");

        patchLog(admin(), id, """
                {"status":"OPEN","version":1}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
        assertThat(auditCount(id)).isZero();
        assertThat(jdbc.queryForObject("SELECT version FROM question_logs WHERE id = ?",
                Integer.class, id)).isEqualTo(1);
    }

    @Test
    @DisplayName("처리 완료를 다시 열 수 있다")
    void 다시_열_수_있다() throws Exception {
        Long id = insertLog(businessId(), "다시 열 질문", "NO_EVIDENCE", true,
                "RESOLVED", null, null, 0);

        patchLog(admin(), id, """
                {"status":"OPEN","version":1}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"));
    }

    @Test
    @DisplayName("연결할 의도는 같은 사업의 것이어야 하고 내려둔 의도는 허용한다")
    void 연결할_의도를_검사한다() throws Exception {
        Long other = insertOtherBusiness();
        Long foreign = insertIntent(other, "INT-F", true);
        Long inactive = insertIntent(businessId(), "INT-OFF", false);
        Long id = openLog("연결 확인");
        MockHttpSession session = admin();

        for (String linked : new String[]{String.valueOf(foreign), "999999"}) {
            patchLog(session, id, """
                    {"status":"RESOLVED","linkedIntentId":"%s","version":1}""".formatted(linked))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.fields[0].field").value("linkedIntentId"))
                    .andExpect(jsonPath("$.error.fields[0].code").value("NOT_FOUND"));
        }
        patchLog(session, id, """
                {"status":"RESOLVED","linkedIntentId":"abc","version":1}""")
                .andExpect(status().isUnprocessableContent());
        assertThat(dbString("status", id)).isEqualTo("OPEN");

        patchLog(session, id, """
                {"status":"RESOLVED","linkedIntentId":"%s","version":1}""".formatted(inactive))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.linkedIntentId").value(String.valueOf(inactive)));
    }

    @Test
    @DisplayName("version이 다르면 409이고 아무것도 바뀌지 않는다")
    void version이_다르면_충돌이다() throws Exception {
        Long id = openLog("충돌 확인");

        patchLog(admin(), id, """
                {"status":"RESOLVED","version":5}""")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("VERSION_CONFLICT"));
        assertThat(dbString("status", id)).isEqualTo("OPEN");
        assertThat(auditCount(id)).isZero();
    }

    @Test
    @DisplayName("없는 기록은 404이고 경로 형식이 틀리면 400이다")
    void 없는_기록은_찾을_수_없다() throws Exception {
        MockHttpSession session = admin();

        patchLog(session, 999999, """
                {"status":"RESOLVED","version":1}""").andExpect(status().isNotFound());
        patchLog(session, "abc", """
                {"status":"RESOLVED","version":1}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
    }

    @Test
    @DisplayName("status가 틀리거나 없고 version이 없으면 422다")
    void 본문을_검사한다() throws Exception {
        Long id = openLog("본문 검사");
        MockHttpSession session = admin();

        for (String body : new String[]{
                """
                {"status":"ABC","version":1}""",
                """
                {"version":1}""",
                """
                {"status":"RESOLVED"}""",
                """
                {"status":"RESOLVED","resolution":"   ","version":1}""",
                """
                {"status":"RESOLVED","resolution":"%s","version":1}""".formatted("가".repeat(2001))}) {
            patchLog(session, id, body).andExpect(status().isUnprocessableContent());
        }
        assertThat(dbString("status", id)).isEqualTo("OPEN");
    }

    @Test
    @DisplayName("질문 문장은 바꿀 수 없다. 모르는 필드는 422다")
    void 질문은_바꿀_수_없다() throws Exception {
        Long id = openLog("원래 질문");

        patchLog(admin(), id, """
                {"status":"RESOLVED","question":"바꾼 질문","version":1}""")
                .andExpect(status().isUnprocessableContent());
        assertThat(dbString("question", id)).isEqualTo("원래 질문");
    }
}
