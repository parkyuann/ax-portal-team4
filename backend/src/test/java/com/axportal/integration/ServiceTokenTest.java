package com.axportal.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.sql.Date;
import java.time.LocalDate;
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

/**
 * F25 서비스 토큰(OPS06~08)과 연동 API 인증, 요약(INT01).
 *
 * 공통 테스트 P04(폐기한 토큰으로 요약 호출 → 401)와 P05(서비스 토큰으로 완료 API → 거부),
 * 통합 시연 8번(발급 → 요약 호출 → 폐기 → 같은 호출 401)을 그대로 옮긴다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class ServiceTokenTest {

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

    private MockHttpSession assignee() throws Exception {
        return login("t-active@example.com", "테스트활성1");
    }

    private Long idOf(String table, String code) {
        return jdbc.queryForObject("SELECT id FROM " + table + " WHERE code = ?", Long.class, code);
    }

    private Long businessId() {
        return idOf("businesses", "TBIZ");
    }

    private Long userId(String email) {
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    /** 발급하고 원문 토큰을 돌려준다. 원문은 이 응답에서만 볼 수 있다. */
    private String issue(Long... businessIds) throws Exception {
        String ids = String.join(",", java.util.Arrays.stream(businessIds)
                .map(id -> "\"" + id + "\"").toList());
        String body = mockMvc.perform(post("/api/admin/api-clients")
                        .session(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"현황 화면\",\"scope\":\"READ\",\"businessIds\":[" + ids + "]}")
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    private Long insertCourse(String externalKey) {
        jdbc.update("""
                INSERT INTO courses
                    (business_id, external_key, name, start_date, end_date,
                     capacity, length_type, org_unit_id)
                VALUES (?, ?, ?, ?, ?, 30, 'LONG', ?)
                """,
                businessId(), externalKey, "예시 과정 " + externalKey,
                Date.valueOf(LocalDate.now().minusMonths(1)),
                Date.valueOf(LocalDate.now().plusMonths(1)),
                idOf("org_units", "TORG1"));
        return jdbc.queryForObject(
                "SELECT id FROM courses WHERE external_key = ?", Long.class, externalKey);
    }

    private Long insertTask(Long courseId, String title, LocalDate raw, LocalDate due,
                            String shiftReasons, boolean needsReview) {
        jdbc.update("""
                INSERT INTO tasks
                    (business_id, course_id, area_id, title, needs_review, cycle_no,
                     base_date, offset_days, raw_date, due_date, shift_reasons, status, base_type)
                VALUES (?, ?, ?, ?, ?, 0, ?, 0, ?, ?, ?::text[], 'TODO', 'START')
                """,
                businessId(), courseId, idOf("areas", "TAREA1"), title, needsReview,
                Date.valueOf(raw), Date.valueOf(raw), Date.valueOf(due), shiftReasons);
        return jdbc.queryForObject(
                "SELECT id FROM tasks WHERE course_id = ? AND title = ?", Long.class, courseId, title);
    }

    private void markDone(Long taskId) {
        jdbc.update("""
                UPDATE tasks SET status = 'DONE', completed_by = ?, completed_at = now()
                 WHERE id = ?
                """, userId("t-active@example.com"), taskId);
    }

    private ResultActions summary(String token, String externalKey, Long businessId) throws Exception {
        var request = get("/api/integration/courses/" + externalKey + "/summary")
                .param("businessId", String.valueOf(businessId));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return mockMvc.perform(request);
    }

    // =====================================================
    // OPS06~08 토큰 관리
    // =====================================================

    @Test
    @DisplayName("발급하면 원문은 응답에 한 번만 나오고 DB에는 해시만 남는다")
    void 발급_원문은_한_번만() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/admin/api-clients")
                        .session(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"현황 화면\",\"scope\":\"READ\",\"businessIds\":[\"%d\"]}"
                                .formatted(businessId()))
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.client.name").value("현황 화면"))
                .andExpect(jsonPath("$.client.scope").value("READ"))
                .andExpect(jsonPath("$.client.businessIds[0]").value(String.valueOf(businessId())))
                .andExpect(jsonPath("$.client.revokedAt").doesNotExist())
                .andExpect(jsonPath("$.client.tokenHash").doesNotExist())
                .andReturn();
        String token = JsonPath.read(result.getResponse().getContentAsString(), "$.token");

        assertThat(token).hasSizeGreaterThanOrEqualTo(40);
        String stored = jdbc.queryForObject("SELECT token_hash FROM api_clients", String.class);
        assertThat(stored).isNotEqualTo(token).doesNotContain(token);
        // 감사 기록에도 원문이 없다
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs
                 WHERE action = 'API_CLIENT_CREATE' AND coalesce(changes::text, '') LIKE ?
                """, Integer.class, "%" + token + "%")).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action = 'API_CLIENT_CREATE'", Integer.class))
                .isEqualTo(1);

        mockMvc.perform(get("/api/admin/api-clients").session(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].token").doesNotExist())
                .andExpect(jsonPath("$.items[0].tokenHash").doesNotExist())
                .andExpect(jsonPath("$.items[0].businessIds[0]").value(String.valueOf(businessId())));
    }

    @Test
    @DisplayName("관리자가 아니면 목록·발급·폐기가 403, CSRF가 없으면 발급이 403이다")
    void 관리자만() throws Exception {
        MockHttpSession session = assignee();
        mockMvc.perform(get("/api/admin/api-clients").session(session))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/api-clients").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"x\",\"scope\":\"READ\",\"businessIds\":[\"%d\"]}"
                                .formatted(businessId()))
                        .with(csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/admin/api-clients/1").session(session).with(csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/api-clients").session(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"x\",\"scope\":\"READ\",\"businessIds\":[\"%d\"]}"
                                .formatted(businessId())))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("이름·scope·사업이 틀리면 422다. 쓰기 scope는 발급하지 않는다")
    void 발급_검증() throws Exception {
        for (String body : new String[] {
                "{\"name\":\"\",\"scope\":\"READ\",\"businessIds\":[\"%d\"]}",
                "{\"name\":\"x\",\"scope\":\"WRITE\",\"businessIds\":[\"%d\"]}",
                "{\"name\":\"x\",\"scope\":\"READ\",\"businessIds\":[]}",
                "{\"name\":\"x\",\"scope\":\"READ\",\"businessIds\":[\"999999\"]}"}) {
            mockMvc.perform(post("/api/admin/api-clients").session(admin())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body.contains("%d") ? body.formatted(businessId()) : body)
                            .with(csrf()))
                    .andExpect(status().isUnprocessableContent());
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM api_clients", Integer.class)).isZero();
    }

    @Test
    @DisplayName("폐기는 204이고 다시 폐기해도 204, 없는 토큰은 404다")
    void 폐기() throws Exception {
        issue(businessId());
        Long id = jdbc.queryForObject("SELECT id FROM api_clients", Long.class);

        mockMvc.perform(delete("/api/admin/api-clients/" + id).session(admin()).with(csrf()))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/admin/api-clients/" + id).session(admin()).with(csrf()))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/admin/api-clients/999999").session(admin()).with(csrf()))
                .andExpect(status().isNotFound());

        assertThat(jdbc.queryForObject(
                "SELECT revoked_at IS NOT NULL FROM api_clients WHERE id = ?", Boolean.class, id)).isTrue();
        // 폐기는 행을 지우지 않는다. 감사 기록은 처음 폐기 한 번만 남는다
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action = 'API_CLIENT_REVOKE'", Integer.class))
                .isEqualTo(1);
    }

    // =====================================================
    // 연동 API 인증 (P04, P05, 시연 8번)
    // =====================================================

    @Test
    @DisplayName("시연 8번: 발급한 토큰으로 요약을 받고, 폐기한 뒤 같은 호출은 401 TOKEN_REVOKED다 (P04)")
    void 발급_호출_폐기() throws Exception {
        insertCourse("C-0001~3");
        String token = issue(businessId());

        MvcResult ok = summary(token, "C-0001~3", businessId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.externalKey").value("C-0001~3"))
                .andReturn();
        // 토큰 인증은 이 요청에만 둔다. 세션이 생기면 쿠키 하나로 토큰 없이 다시 들어올 수 있다.
        // MockMvc는 Set-Cookie를 만들지 않으므로 헤더 대신 세션이 생겼는지로 본다
        assertThat(ok.getRequest().getSession(false)).isNull();

        Long id = jdbc.queryForObject("SELECT id FROM api_clients", Long.class);
        mockMvc.perform(delete("/api/admin/api-clients/" + id).session(admin()).with(csrf()))
                .andExpect(status().isNoContent());

        summary(token, "C-0001~3", businessId())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("TOKEN_REVOKED"));
    }

    @Test
    @DisplayName("P05: 서비스 토큰으로 일반 API(완료)를 부르면 401 WRONG_AUTH_TYPE이다")
    void 서비스_토큰으로_일반_API() throws Exception {
        String token = issue(businessId());
        Long course = insertCourse("C-0001~3");
        Long task = insertTask(course, "예시 할 일", LocalDate.now().plusDays(3),
                LocalDate.now().plusDays(3), "{}", false);

        mockMvc.perform(post("/api/tasks/" + task + "/complete")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":1}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("WRONG_AUTH_TYPE"));
        mockMvc.perform(get("/api/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("WRONG_AUTH_TYPE"));
        assertThat(jdbc.queryForObject("SELECT status FROM tasks WHERE id = ?", String.class, task))
                .isEqualTo("TODO");
    }

    @Test
    @DisplayName("사람 세션으로 연동 API를 부르면 401 WRONG_AUTH_TYPE, 토큰이 없거나 틀리면 401 UNAUTHENTICATED다")
    void 연동_API는_토큰만() throws Exception {
        insertCourse("C-0001~3");
        mockMvc.perform(get("/api/integration/courses/C-0001~3/summary").session(admin())
                        .param("businessId", String.valueOf(businessId())))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("WRONG_AUTH_TYPE"));
        summary(null, "C-0001~3", businessId())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
        summary("axp_wrong-token", "C-0001~3", businessId())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
    }

    @Test
    @DisplayName("호출마다 경로와 응답 코드를 기록하고 마지막 사용 시각을 남긴다. 폐기 뒤 401도 기록한다")
    void 호출_기록() throws Exception {
        insertCourse("C-0001~3");
        String token = issue(businessId());
        Long id = jdbc.queryForObject("SELECT id FROM api_clients", Long.class);

        summary(token, "C-0001~3", businessId()).andExpect(status().isOk());
        summary(token, "C-9999~1", businessId()).andExpect(status().isNotFound());
        jdbc.update("UPDATE api_clients SET revoked_at = now() WHERE id = ?", id);
        summary(token, "C-0001~3", businessId()).andExpect(status().isUnauthorized());
        // 없는 토큰은 가리킬 api_client_id가 없어 기록하지 않는다
        summary("axp_wrong-token", "C-0001~3", businessId()).andExpect(status().isUnauthorized());

        assertThat(jdbc.queryForList(
                "SELECT status_code FROM api_call_logs WHERE api_client_id = ? ORDER BY id",
                Integer.class, id)).containsExactly(200, 404, 401);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM api_call_logs", Integer.class))
                .isEqualTo(3);
        assertThat(jdbc.queryForObject(
                "SELECT request_path FROM api_call_logs WHERE api_client_id = ? ORDER BY id LIMIT 1",
                String.class, id)).isEqualTo("/api/integration/courses/C-0001~3/summary");
        assertThat(jdbc.queryForObject(
                "SELECT last_used_at IS NOT NULL FROM api_clients WHERE id = ?", Boolean.class, id))
                .isTrue();
    }

    // =====================================================
    // INT01 과정 요약
    // =====================================================

    @Test
    @DisplayName("INT01: 건수와 가장 빠른 미완료 마감을 주고 이름·메모는 넣지 않는다")
    void 요약_내용() throws Exception {
        Long course = insertCourse("C-0001~3");
        LocalDate today = LocalDate.now();
        Long late = insertTask(course, "지난 일", today.minusDays(2), today.minusDays(2), "{}", false);
        insertTask(course, "다음 일", today.plusDays(6), today.plusDays(4), "{SUNDAY}", false);
        Long review = insertTask(course, "확인 대기", today.minusDays(1), today.minusDays(1), "{}", true);
        insertTask(course, "나중 일", today.plusDays(30), today.plusDays(30), "{}", false);
        // 마감 없는 상시 업무는 건수에서 뺀다(HOM01과 같은 기준). total이 4여야 한다
        jdbc.update("""
                INSERT INTO tasks
                    (business_id, course_id, area_id, title, cycle_no, offset_days, status, base_type)
                VALUES (?, ?, ?, '상시 일', 0, 0, 'TODO', 'ALWAYS')
                """, businessId(), course, idOf("areas", "TAREA1"));
        markDone(review);
        jdbc.update("""
                INSERT INTO completion_logs (task_id, course_id, action, acted_as, actor_id, memo)
                VALUES (?, ?, 'COMPLETE', 'SELF', ?, '메모 원문')
                """, review, course, userId("t-active@example.com"));
        String token = issue(businessId());

        String body = summary(token, "C-0001~3", businessId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.done").value(1))
                .andExpect(jsonPath("$.overdue").value(1))
                .andExpect(jsonPath("$.awaitingReview").value(1))
                .andExpect(jsonPath("$.nextDue.title").value("지난 일"))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("메모 원문").doesNotContain("테스트활성1")
                .doesNotContain("t-active@example.com");
        assertThat((String) JsonPath.read(body, "$.lastActivityAt")).endsWith("+09:00");

        markDone(late);
        summary(token, "C-0001~3", businessId())
                .andExpect(jsonPath("$.overdue").value(0))
                .andExpect(jsonPath("$.nextDue.title").value("다음 일"))
                .andExpect(jsonPath("$.nextDue.dueDate").value(today.plusDays(4).toString()))
                .andExpect(jsonPath("$.nextDue.rawDate").value(today.plusDays(6).toString()))
                .andExpect(jsonPath("$.nextDue.shiftReason").value("SUNDAY"));
    }

    @Test
    @DisplayName("INT01: 토큰에 허용되지 않은 사업은 403, 없는 과정은 404, businessId가 없으면 400이다")
    void 요약_범위() throws Exception {
        insertCourse("C-0001~3");
        jdbc.update("INSERT INTO businesses (code, name, display_order, active) VALUES ('TBIZ2', '테스트 사업 2', 2, true)");
        Long other = idOf("businesses", "TBIZ2");
        String token = issue(other);

        summary(token, "C-0001~3", businessId()).andExpect(status().isForbidden());
        String allowed = issue(businessId());
        summary(allowed, "C-9999~1", businessId()).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/integration/courses/C-0001~3/summary")
                        .header("Authorization", "Bearer " + allowed))
                .andExpect(status().isBadRequest());

        // 보관한 과정은 없는 과정과 같게 404다
        jdbc.update("UPDATE courses SET archived_at = now(), archived_by = ? WHERE external_key = ?",
                userId("t-admin@example.com"), "C-0001~3");
        summary(allowed, "C-0001~3", businessId()).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("호출 기록 저장이 실패해도 요약 응답은 200이다")
    void 기록_실패는_응답을_바꾸지_않는다() throws Exception {
        insertCourse("C-0001~3");
        String token = issue(businessId());
        // 기록 테이블을 잠시 없애 INSERT를 실패시킨다. 테스트 트랜잭션이 끝나면 되돌아간다.
        // 실패한 뒤 이 트랜잭션은 더 쓸 수 없으므로 DB 확인 없이 응답만 본다
        jdbc.execute("ALTER TABLE api_call_logs RENAME TO api_call_logs_off");

        summary(token, "C-0001~3", businessId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.externalKey").value("C-0001~3"));
    }
}
