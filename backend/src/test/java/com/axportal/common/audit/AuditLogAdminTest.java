package com.axportal.common.audit;

import java.time.LocalDate;
import java.time.ZoneId;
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

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * OPS05 감사 기록 조회.
 *
 * 로그인 등으로 다른 기록이 생길 수 있어, 기록은 TEST_TARGET 대상으로 직접 넣고
 * 그 대상으로 걸러서 본다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class AuditLogAdminTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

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

    private Long adminId() {
        return jdbc.queryForObject(
                "SELECT id FROM users WHERE email = 't-admin@example.com'", Long.class);
    }

    private Long businessId() {
        return jdbc.queryForObject("SELECT id FROM businesses WHERE code = 'TBIZ'", Long.class);
    }

    /** targetId는 테스트 안에서 겹치지 않게 쓴다. 그 값으로 id를 찾는다. */
    private Long insertLog(Long businessId, String action, String targetId, Long actorId,
                           String changesJson, int daysAgo) {
        jdbc.update("""
                INSERT INTO audit_logs
                    (business_id, action, target_type, target_id, actor_id, changes, created_at)
                VALUES (?, ?, 'TEST_TARGET', ?, ?, CAST(? AS jsonb),
                        now() - (? * interval '1 day'))""",
                businessId, action, targetId, actorId, changesJson, daysAgo);
        return jdbc.queryForObject("""
                SELECT id FROM audit_logs
                 WHERE target_type = 'TEST_TARGET' AND target_id = ?
                 ORDER BY id DESC LIMIT 1""", Long.class, targetId);
    }

    private ResultActions list(MockHttpSession session, String query) throws Exception {
        return mockMvc.perform(
                get("/api/admin/audit-logs?targetType=TEST_TARGET" + query).session(session));
    }

    // =====================================================
    // 권한
    // =====================================================

    @Test
    @DisplayName("로그인하지 않으면 401이다")
    void 로그인이_필요하다() throws Exception {
        mockMvc.perform(get("/api/admin/audit-logs")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("관리자가 아니면 403이다")
    void 관리자만_볼_수_있다() throws Exception {
        mockMvc.perform(get("/api/admin/audit-logs")
                        .session(login("t-lead1@example.com", "테스트리더1")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/audit-logs")
                        .session(login("t-active@example.com", "테스트활성1")))
                .andExpect(status().isForbidden());
    }

    // =====================================================
    // 목록
    // =====================================================

    @Test
    @DisplayName("최신순이고 id는 문자열이며 시스템 작업은 actorId가 없다")
    void 최신순으로_준다() throws Exception {
        Long business = businessId();
        insertLog(business, "TEST_OLD", "t-1", adminId(), null, 3);
        Long newest = insertLog(null, "TEST_NEW", "t-2", null, null, 1);

        list(admin(), "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.items[0].id").value(String.valueOf(newest)))
                .andExpect(jsonPath("$.items[0].action").value("TEST_NEW"))
                .andExpect(jsonPath("$.items[0].targetType").value("TEST_TARGET"))
                .andExpect(jsonPath("$.items[0].targetId").value("t-2"))
                .andExpect(jsonPath("$.items[0].businessId").doesNotExist())
                .andExpect(jsonPath("$.items[0].actorId").doesNotExist())
                .andExpect(jsonPath("$.items[0].createdAt").exists())
                .andExpect(jsonPath("$.items[0].changes.length()").value(0))
                .andExpect(jsonPath("$.items[1].action").value("TEST_OLD"))
                .andExpect(jsonPath("$.items[1].businessId").value(String.valueOf(business)))
                .andExpect(jsonPath("$.items[1].actorId").value(String.valueOf(adminId())));
    }

    @Test
    @DisplayName("fields는 필드 이름마다 한 항목으로 푼다")
    void 필드_목록을_푼다() throws Exception {
        insertLog(null, "TEST_FIELDS", "t-fields", adminId(),
                """
                {"fields":"status,resolution"}""", 0);

        list(admin(), "&targetId=t-fields")
                .andExpect(jsonPath("$.items[0].changes.length()").value(2))
                .andExpect(jsonPath("$.items[0].changes[0].field").value("status"))
                .andExpect(jsonPath("$.items[0].changes[0].before").doesNotExist())
                .andExpect(jsonPath("$.items[0].changes[0].after").doesNotExist())
                .andExpect(jsonPath("$.items[0].changes[1].field").value("resolution"));
    }

    @Test
    @DisplayName("이전 값과 이후 값이 짝이면 한 항목으로 합치고 나머지는 after에 담는다")
    void 이전_값과_이후_값을_합친다() throws Exception {
        insertLog(null, "TEST_COURSE", "t-course", adminId(),
                """
                {"startDateBefore":"2026-01-01","startDateAfter":"2026-01-05",
                 "recalculated":"3"}""", 0);
        insertLog(null, "TEST_FILE", "t-file", adminId(),
                """
                {"oldFileHash":"aaa","newFileHash":"bbb","oldFileSize":"10","newFileSize":"20"}""",
                0);

        list(admin(), "&targetId=t-course")
                .andExpect(jsonPath("$.items[0].changes.length()").value(2))
                .andExpect(jsonPath("$.items[0].changes[0].field").value("startDate"))
                .andExpect(jsonPath("$.items[0].changes[0].before").value("2026-01-01"))
                .andExpect(jsonPath("$.items[0].changes[0].after").value("2026-01-05"))
                .andExpect(jsonPath("$.items[0].changes[1].field").value("recalculated"))
                .andExpect(jsonPath("$.items[0].changes[1].before").doesNotExist())
                .andExpect(jsonPath("$.items[0].changes[1].after").value("3"));

        list(admin(), "&targetId=t-file")
                .andExpect(jsonPath("$.items[0].changes.length()").value(2))
                .andExpect(jsonPath("$.items[0].changes[0].field").value("fileHash"))
                .andExpect(jsonPath("$.items[0].changes[0].before").value("aaa"))
                .andExpect(jsonPath("$.items[0].changes[0].after").value("bbb"))
                .andExpect(jsonPath("$.items[0].changes[1].field").value("fileSize"))
                .andExpect(jsonPath("$.items[0].changes[1].before").value("10"))
                .andExpect(jsonPath("$.items[0].changes[1].after").value("20"));
    }

    @Test
    @DisplayName("토큰이나 웹훅 주소처럼 보이는 값은 가린다")
    void 민감한_값은_가린다() throws Exception {
        insertLog(null, "TEST_MASK", "t-mask", adminId(),
                """
                {"reason":"MISTAKE","webhookUrl":"https://hooks.example.com/secret",
                 "accessToken":"abc"}""", 0);

        list(admin(), "&targetId=t-mask")
                .andExpect(jsonPath("$.items[0].changes.length()").value(3))
                .andExpect(jsonPath("$.items[0].changes[0].field").value("accessToken"))
                .andExpect(jsonPath("$.items[0].changes[0].after").value("***"))
                .andExpect(jsonPath("$.items[0].changes[1].field").value("reason"))
                .andExpect(jsonPath("$.items[0].changes[1].after").value("MISTAKE"))
                .andExpect(jsonPath("$.items[0].changes[2].field").value("webhookUrl"))
                .andExpect(jsonPath("$.items[0].changes[2].after").value("***"));
    }

    @Test
    @DisplayName("action, targetId, businessId로 거를 수 있다")
    void 조건으로_거른다() throws Exception {
        Long business = businessId();
        insertLog(business, "TEST_A", "t-1", adminId(), null, 3);
        insertLog(null, "TEST_A", "t-2", adminId(), null, 2);
        insertLog(business, "TEST_B", "t-3", adminId(), null, 1);
        MockHttpSession session = admin();

        list(session, "&action=TEST_A").andExpect(jsonPath("$.totalElements").value(2));
        list(session, "&targetId=t-3").andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].action").value("TEST_B"));
        list(session, "&businessId=" + business)
                .andExpect(jsonPath("$.totalElements").value(2));
        list(session, "&businessId=" + business + "&action=TEST_A")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].targetId").value("t-1"));
        list(session, "&action=NONE").andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    @DisplayName("from과 to는 KST 기준으로 그날을 포함해 거른다")
    void 기간으로_거른다() throws Exception {
        insertLog(null, "TEST_D5", "t-5", adminId(), null, 5);
        insertLog(null, "TEST_D3", "t-3", adminId(), null, 3);
        insertLog(null, "TEST_D1", "t-1", adminId(), null, 1);
        LocalDate today = LocalDate.now(KST);
        MockHttpSession session = admin();

        list(session, "&from=" + today.minusDays(4))
                .andExpect(jsonPath("$.totalElements").value(2));
        list(session, "&to=" + today.minusDays(3))
                .andExpect(jsonPath("$.totalElements").value(2));
        list(session, "&from=" + today.minusDays(3) + "&to=" + today.minusDays(3))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].action").value("TEST_D3"));
    }

    @Test
    @DisplayName("page와 size로 나눠 담는다")
    void 나눠_담는다() throws Exception {
        for (int i = 1; i <= 3; i++) {
            insertLog(null, "TEST_P" + i, "t-p" + i, adminId(), null, 4 - i);
        }

        list(admin(), "&page=2&size=1")
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.items[0].action").value("TEST_P2"));
    }

    @Test
    @DisplayName("조건이 틀리면 400이고 없는 사업은 403이다")
    void 조회_조건을_검사한다() throws Exception {
        MockHttpSession session = admin();
        LocalDate today = LocalDate.now(KST);

        for (String query : new String[]{
                "&page=0", "&size=0", "&size=101", "&businessId=abc",
                "&from=2026-13-01", "&to=어제",
                "&from=" + today + "&to=" + today.minusDays(1)}) {
            list(session, query)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
        }
        list(session, "&businessId=999999").andExpect(status().isForbidden());
    }
}
