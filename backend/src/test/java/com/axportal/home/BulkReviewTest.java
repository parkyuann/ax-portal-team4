package com.axportal.home;

import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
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
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HOM04 일괄 확인.
 *
 * 항목별 판정은 TSK06과 같은 코드라 여기서는 항목마다 결과가 갈리는지와 멱등 처리를
 * 본다. 시험은 한 트랜잭션 안에서 돌아서, 한 항목의 실패가 롤백 표시만 남기고 뒤
 * 항목은 그대로 처리된다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class BulkReviewTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final String PATH = "/api/tasks/reviews/bulk";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper objectMapper;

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

    private MockHttpSession leader1() throws Exception {
        return login("t-lead1@example.com", "테스트리더1");
    }

    private MockHttpSession assignee() throws Exception {
        return login("t-active@example.com", "테스트활성1");
    }

    private Long idOf(String table, String code) {
        return jdbc.queryForObject("SELECT id FROM " + table + " WHERE code = ?", Long.class, code);
    }

    private Long userId(String email) {
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private Long businessId() {
        return idOf("businesses", "TBIZ");
    }

    private Long insertCourse(String externalKey, String orgCode) {
        jdbc.update("""
                INSERT INTO courses
                    (business_id, external_key, name, start_date, end_date,
                     capacity, length_type, org_unit_id)
                VALUES (?, ?, ?, ?, ?, 30, 'LONG', ?)
                """,
                businessId(), externalKey, "예시 과정 " + externalKey,
                Date.valueOf(LocalDate.now(KST).minusMonths(1)),
                Date.valueOf(LocalDate.now(KST).plusMonths(1)),
                idOf("org_units", orgCode));
        return jdbc.queryForObject(
                "SELECT id FROM courses WHERE external_key = ?", Long.class, externalKey);
    }

    /** 확인이 필요하고 완료된 할 일. reviewed가 참이면 이미 확인된 상태로 넣는다. */
    private Long insertDone(Long courseId, String title, boolean reviewed) {
        return insertTask(courseId, title, true, true, reviewed);
    }

    private Long insertTask(Long courseId, String title, boolean done, boolean needsReview,
                            boolean reviewed) {
        Date due = Date.valueOf(LocalDate.now(KST).plusDays(1));
        Timestamp now = Timestamp.from(Instant.now());
        jdbc.update("""
                INSERT INTO tasks
                    (business_id, course_id, area_id, title, needs_review, cycle_no,
                     base_date, offset_days, raw_date, due_date, shift_reasons, status,
                     base_type, completed_by, completed_at, reviewed_by, reviewed_at)
                VALUES (?, ?, ?, ?, ?, 0, ?, 0, ?, ?, '{}', ?, 'START', ?, ?, ?, ?)
                """,
                businessId(), courseId, idOf("areas", "TAREA1"), title, needsReview,
                due, due, due, done ? "DONE" : "TODO",
                done ? userId("t-active@example.com") : null, done ? now : null,
                reviewed ? userId("t-lead1@example.com") : null, reviewed ? now : null);
        return jdbc.queryForObject(
                "SELECT id FROM tasks WHERE course_id = ? AND title = ?",
                Long.class, courseId, title);
    }

    private int versionOf(Long taskId) {
        return jdbc.queryForObject("SELECT version FROM tasks WHERE id = ?", Integer.class, taskId);
    }

    private int reviewLogs(Long taskId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM completion_logs WHERE task_id = ? AND action = 'REVIEW'",
                Integer.class, taskId);
    }

    private String item(Long taskId, int version) {
        return """
                {"taskId":"%d","version":%d}""".formatted(taskId, version);
    }

    private String body(String... items) {
        return "{\"items\":[" + String.join(",", items) + "]}";
    }

    private ResultActions bulk(MockHttpSession session, String key, String body) throws Exception {
        var request = post(PATH)
                .session(session)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
        if (key != null) {
            request = request.header("Idempotency-Key", key);
        }
        return mockMvc.perform(request);
    }

    private BulkReviewRequest requestOf(Long taskId, int version) {
        return new BulkReviewRequest(
                List.of(new BulkReviewRequest.Item(String.valueOf(taskId), version)));
    }

    @Test
    @DisplayName("항목마다 결과가 갈리고 성공한 항목만 확인 기록이 남는다")
    void 부분_성공이다() throws Exception {
        Long mine = insertCourse("C-0001", "TORG1");
        Long other = insertCourse("C-0002", "TORG2");
        Long ok = insertDone(mine, "확인할 일", false);
        Long open = insertTask(mine, "미완료 일", false, true, false);
        Long already = insertDone(mine, "이미 확인된 일", true);
        Long stale = insertDone(mine, "낡은 버전 일", false);
        Long foreign = insertDone(other, "다른 조직 일", false);

        bulk(leader1(), "key-1", body(
                item(ok, versionOf(ok)),
                item(open, versionOf(open)),
                item(already, versionOf(already)),
                item(stale, 99),
                item(foreign, versionOf(foreign))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results.length()").value(5))
                .andExpect(jsonPath("$.results[0].taskId").value(String.valueOf(ok)))
                .andExpect(jsonPath("$.results[0].success").value(true))
                .andExpect(jsonPath("$.results[0].task.id").value(String.valueOf(ok)))
                .andExpect(jsonPath("$.results[0].error").doesNotExist())
                .andExpect(jsonPath("$.results[1].success").value(false))
                .andExpect(jsonPath("$.results[1].task").doesNotExist())
                .andExpect(jsonPath("$.results[1].error.code").value("INVALID_TASK_STATE"))
                .andExpect(jsonPath("$.results[2].error.code").value("ALREADY_REVIEWED"))
                .andExpect(jsonPath("$.results[3].error.code").value("VERSION_CONFLICT"))
                .andExpect(jsonPath("$.results[4].error.code").value("FORBIDDEN"));

        assertEquals(1, reviewLogs(ok));
        assertEquals(0, reviewLogs(open));
        assertEquals(0, reviewLogs(already));
        assertEquals(0, reviewLogs(stale));
        assertEquals(0, reviewLogs(foreign));
    }

    @Test
    @DisplayName("같은 키와 본문을 다시 보내면 처음 응답과 같은 내용을 돌려주고 기록을 늘리지 않는다")
    void 같은_요청은_처음_응답이다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long task = insertDone(course, "확인할 일", false);
        String request = body(item(task, versionOf(task)));

        String first = bulk(leader1(), "key-1", request)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        // 다시 보내도 이미 확인된 것으로 실패하지 않고 처음의 성공을 돌려준다
        String second = bulk(leader1(), "key-1", request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[0].success").value(true))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        // 저장 열이 jsonb라 공백과 키 순서는 달라질 수 있어 내용으로 견준다
        assertEquals(objectMapper.readTree(first), objectMapper.readTree(second));
        assertEquals(1, reviewLogs(task));
    }

    @Test
    @DisplayName("같은 키로 다른 본문을 보내면 409 IDEMPOTENCY_KEY_REUSED다")
    void 같은_키_다른_본문은_409다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long a = insertDone(course, "일 A", false);
        Long b = insertDone(course, "일 B", false);

        bulk(leader1(), "key-1", body(item(a, versionOf(a)))).andExpect(status().isOk());
        bulk(leader1(), "key-1", body(item(b, versionOf(b))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("IDEMPOTENCY_KEY_REUSED"));
        assertEquals(0, reviewLogs(b));
    }

    @Test
    @DisplayName("처리 중인 같은 요청은 409 REQUEST_IN_PROGRESS이고 오래 남은 것은 이어받는다")
    void 처리_중이다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long task = insertDone(course, "확인할 일", false);
        int version = versionOf(task);
        String hash = BulkReviewService.requestHash(requestOf(task, version));
        Long leader = userId("t-lead1@example.com");

        insertKey(leader, "key-1", hash, null, 0, Instant.now().plusSeconds(3600));
        bulk(leader1(), "key-1", body(item(task, version)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("REQUEST_IN_PROGRESS"))
                .andExpect(jsonPath("$.error.retryable").value(true));
        assertEquals(0, reviewLogs(task));

        // 서버가 중간에 죽어 처리 중으로 오래 남은 행은 새 요청이 이어받는다
        jdbc.update("UPDATE idempotency_keys SET created_at = ? WHERE idempotency_key = 'key-1'",
                Timestamp.from(Instant.now().minusSeconds(600)));
        bulk(leader1(), "key-1", body(item(task, version)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[0].success").value(true));
        assertEquals(1, reviewLogs(task));
    }

    @Test
    @DisplayName("만료된 키는 없던 것으로 보고 새로 처리한다")
    void 만료된_키는_새로_처리한다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long task = insertDone(course, "확인할 일", false);
        int version = versionOf(task);
        String hash = BulkReviewService.requestHash(requestOf(task, version));

        insertKey(userId("t-lead1@example.com"), "key-1", hash, "{\"results\":[]}", 200,
                Instant.now().minusSeconds(60));

        bulk(leader1(), "key-1", body(item(task, version)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results.length()").value(1))
                .andExpect(jsonPath("$.results[0].success").value(true));
        assertEquals(1, reviewLogs(task));
    }

    private void insertKey(Long userId, String key, String hash, String responseBody,
                           int responseStatus, Instant expiresAt) {
        jdbc.update("""
                INSERT INTO idempotency_keys
                    (user_id, request_path, idempotency_key, request_hash,
                     response_status, response_body, expires_at)
                VALUES (?, ?, ?, ?, ?, ?::jsonb, ?)
                """,
                userId, PATH, key, hash,
                responseBody == null ? null : responseStatus, responseBody,
                Timestamp.from(expiresAt));
    }

    @Test
    @DisplayName("Idempotency-Key가 없거나 128자를 넘으면 422다")
    void 키가_잘못되면_422다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long task = insertDone(course, "확인할 일", false);
        String request = body(item(task, versionOf(task)));

        bulk(leader1(), null, request)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.fields[0].field").value("Idempotency-Key"));
        bulk(leader1(), "k".repeat(129), request)
                .andExpect(status().isUnprocessableContent());
        assertEquals(0, reviewLogs(task));
    }

    @Test
    @DisplayName("항목이 없거나 100개를 넘거나 같은 할 일이 겹치면 422다")
    void 항목이_잘못되면_422다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long task = insertDone(course, "확인할 일", false);
        int version = versionOf(task);

        bulk(leader1(), "key-1", "{\"items\":[]}")
                .andExpect(status().isUnprocessableContent());

        String[] many = new String[101];
        java.util.Arrays.fill(many, item(task, version));
        bulk(leader1(), "key-2", body(many))
                .andExpect(status().isUnprocessableContent());

        bulk(leader1(), "key-3", body(item(task, version), item(task, version)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("DUPLICATE"));
        assertEquals(0, reviewLogs(task));
    }

    @Test
    @DisplayName("담당자는 요청 전체가 403이다")
    void 담당자는_403이다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long task = insertDone(course, "확인할 일", false);

        bulk(assignee(), "key-1", body(item(task, versionOf(task))))
                .andExpect(status().isForbidden());
        assertEquals(0, reviewLogs(task));
    }

    @Test
    @DisplayName("없는 할 일은 항목 오류 NOT_FOUND이고 나머지는 처리한다")
    void 없는_할_일은_항목_오류다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long task = insertDone(course, "확인할 일", false);

        bulk(leader1(), "key-1", body(item(999999L, 0), item(task, versionOf(task))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[0].error.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.results[1].success").value(true));
        assertEquals(1, reviewLogs(task));
    }
}