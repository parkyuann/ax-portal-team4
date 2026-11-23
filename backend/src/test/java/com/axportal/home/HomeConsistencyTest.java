package com.axportal.home;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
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
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 홈 API끼리, 그리고 홈과 다른 화면 사이에서 같은 것을 같은 숫자로 세는지 본다.
 *
 * 판정 기준이 서로 다른 데이터(tasks 열과 처리 기록)에서 나오는 숫자는 한쪽만 고치면
 * 어긋난다. 날짜는 오늘 기준 상대값이고, 분류 경계에 걸리는 값의 분류는 단언하지 않고
 * 두 쪽이 같은지만 견준다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class HomeConsistencyTest {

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

    private LocalDate today() {
        return LocalDate.now(KST);
    }

    private Long insertCourse(String externalKey, String orgCode) {
        jdbc.update("""
                INSERT INTO courses
                    (business_id, external_key, name, start_date, end_date,
                     capacity, length_type, org_unit_id)
                VALUES (?, ?, ?, ?, ?, 30, 'LONG', ?)
                """,
                businessId(), externalKey, "예시 과정 " + externalKey,
                Date.valueOf(today().minusMonths(6)),
                Date.valueOf(today().plusMonths(6)),
                idOf("org_units", orgCode));
        return jdbc.queryForObject(
                "SELECT id FROM courses WHERE external_key = ?", Long.class, externalKey);
    }

    /** 미완료로 넣는다. dueDate가 null이면 상시 업무다. 90일 전에 만들어진 것으로 한다. */
    private Long insertTask(Long courseId, String title, LocalDate dueDate, boolean needsReview) {
        Date due = dueDate == null ? null : Date.valueOf(dueDate);
        jdbc.update("""
                INSERT INTO tasks
                    (business_id, course_id, area_id, title, needs_review, cycle_no,
                     base_date, offset_days, raw_date, due_date, shift_reasons, status,
                     base_type, created_at)
                VALUES (?, ?, ?, ?, ?, 0, ?, 0, ?, ?, '{}', 'TODO', ?, ?)
                """,
                businessId(), courseId, idOf("areas", "TAREA1"), title, needsReview,
                due, due, due, dueDate == null ? "ALWAYS" : "START",
                Timestamp.from(Instant.now().minusSeconds(90 * 86400L)));
        return jdbc.queryForObject(
                "SELECT id FROM tasks WHERE course_id = ? AND title = ?",
                Long.class, courseId, title);
    }

    private void assign(Long taskId) {
        jdbc.update("INSERT INTO task_assignees (task_id, user_id) VALUES (?, ?)",
                taskId, userId("t-active@example.com"));
        // 앱은 과정 담당자에서 할 일 담당자를 만든다. 같은 상태로 맞춘다(TSK01·HOM01은 둘 다 본다)
        jdbc.update("""
                INSERT INTO course_assignees (course_id, area_id, user_id)
                SELECT course_id, area_id, ? FROM tasks WHERE id = ?
                ON CONFLICT DO NOTHING
                """, userId("t-active@example.com"), taskId);
    }

    private void markDone(Long taskId) {
        jdbc.update("""
                UPDATE tasks SET status = 'DONE', completed_by = ?, completed_at = now()
                 WHERE id = ?
                """, userId("t-active@example.com"), taskId);
    }

    private void markReviewed(Long taskId) {
        jdbc.update("UPDATE tasks SET reviewed_by = ?, reviewed_at = now() WHERE id = ?",
                userId("t-lead1@example.com"), taskId);
    }

    private void log(Long taskId, Long courseId, String action, String email, int minutesAgo) {
        jdbc.update("""
                INSERT INTO completion_logs
                    (task_id, course_id, action, acted_as, actor_id, memo, created_at)
                VALUES (?, ?, ?, 'SELF', ?, NULL, ?)
                """, taskId, courseId, action, userId(email),
                Timestamp.from(Instant.now().minusSeconds(minutesAgo * 60L)));
    }

    private String json(MockHttpSession session, String path, String... params) throws Exception {
        var request = get(path).session(session)
                .param("businessId", String.valueOf(businessId()));
        for (int i = 0; i < params.length; i += 2) {
            request = request.param(params[i], params[i + 1]);
        }
        return mockMvc.perform(request)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private static int read(String json, String path) {
        Integer value = JsonPath.read(json, path);
        return value;
    }

    @Test
    @DisplayName("담당자 홈의 건수는 내 할 일 목록(TSK01)의 마감 상태별 건수와 같다")
    void 담당자_홈은_내_할_일_목록과_같다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        for (int offset : new int[] {-9, -2, 1, 5, 20}) {
            assign(insertTask(course, "일 " + offset, today().plusDays(offset), false));
        }
        assign(insertTask(course, "상시 일", null, false));
        Long done = insertTask(course, "끝낸 일", today().minusDays(5), false);
        markDone(done);
        assign(done);

        MockHttpSession session = assignee();
        String home = json(session, "/api/home/assignee");

        String[][] pairs = {
                {"overdue", "OVERDUE"},
                {"dueSoon", "DUE_SOON"},
                {"dueWithin7Days", "WITHIN_7_DAYS"},
                {"noDue", "NO_DUE"}};
        for (String[] pair : pairs) {
            String list = json(session, "/api/tasks/my",
                    "status", "TODO", "deadlineState", pair[1]);
            assertEquals(read(list, "$.totalElements"), read(home, "$.counts." + pair[0]),
                    pair[0] + "가 내 할 일 목록과 다릅니다");
        }
        // 날짜와 상관없이 정해지는 두 건수는 값도 확인한다
        assertEquals(2, read(home, "$.counts.overdue"));
        assertEquals(1, read(home, "$.counts.noDue"));
    }

    @Test
    @DisplayName("리더 홈의 확인 대기는 처리 기록 피드의 검토 대기(PENDING)와 같다")
    void 리더_홈_확인_대기는_피드의_PENDING과_같다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");

        Long pending = insertTask(course, "확인 대기", today().plusDays(1), true);
        markDone(pending);
        log(pending, course, "COMPLETE", "t-active@example.com", 30);

        Long reviewed = insertTask(course, "확인 완료", today().plusDays(1), true);
        markDone(reviewed);
        markReviewed(reviewed);
        log(reviewed, course, "COMPLETE", "t-active@example.com", 30);
        log(reviewed, course, "REVIEW", "t-lead1@example.com", 20);

        Long cancelled = insertTask(course, "완료 취소", today().plusDays(1), true);
        log(cancelled, course, "COMPLETE", "t-active@example.com", 30);
        log(cancelled, course, "CANCEL", "t-active@example.com", 20);

        Long noNeed = insertTask(course, "확인 불필요", today().plusDays(1), false);
        markDone(noNeed);
        log(noNeed, course, "COMPLETE", "t-active@example.com", 30);

        MockHttpSession session = leader1();
        String home = json(session, "/api/home/leader");
        String feed = json(session, "/api/completion-logs", "reviewState", "PENDING");

        assertEquals(1, read(feed, "$.totalElements"));
        assertEquals(read(feed, "$.totalElements"), read(home, "$.counts.awaitingReview"),
                "확인 대기가 처리 기록 피드의 검토 대기와 다릅니다");
    }

    @Test
    @DisplayName("폐쇄 조직의 과정은 다른 조직 리더도 홈과 기록에서 보고 일괄 확인한다")
    void 폐쇄_조직은_다른_조직_리더도_확인한다() throws Exception {
        // 질의응답 15번이 명세 1.2절의 "공개 조직은 조회 전용"보다 우선한다(#122)
        // org_units.is_public은 운영이 끝나 기록 열람용으로 남긴 조직이다
        jdbc.update("UPDATE org_units SET is_public = true WHERE code = 'TORG2'");
        Long closed = insertCourse("C-0002", "TORG2");
        Long task = insertTask(closed, "폐쇄 조직 일", today().plusDays(1), true);
        markDone(task);
        log(task, closed, "COMPLETE", "t-active@example.com", 30);
        int version = jdbc.queryForObject(
                "SELECT version FROM tasks WHERE id = ?", Integer.class, task);

        MockHttpSession session = leader1();
        mockMvc.perform(get("/api/home/leader")
                        .session(session)
                        .param("businessId", String.valueOf(businessId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.total").value(1));
        mockMvc.perform(get("/api/completion-logs")
                        .session(session)
                        .param("businessId", String.valueOf(businessId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(post("/api/tasks/reviews/bulk")
                        .session(session)
                        .with(csrf())
                        .header("Idempotency-Key", "closed-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"items":[{"taskId":"%d","version":%d}]}""".formatted(task, version)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[0].success").value(true));
    }
}