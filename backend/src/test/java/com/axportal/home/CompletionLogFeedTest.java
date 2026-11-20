package com.axportal.home;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
 * HOM03 처리 기록 피드.
 *
 * 이력은 처리 API를 거치지 않고 직접 넣는다. 시각은 오늘 기준으로 분 단위 간격을 둔다.
 * 같은 할 일의 이력 순서를 시각으로 가르기 때문에 겹치면 안 된다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class CompletionLogFeedTest {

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
                Date.valueOf(LocalDate.now().minusMonths(1)),
                Date.valueOf(LocalDate.now().plusMonths(1)),
                idOf("org_units", orgCode));
        return jdbc.queryForObject(
                "SELECT id FROM courses WHERE external_key = ?", Long.class, externalKey);
    }

    private Long insertTask(Long courseId, String title) {
        LocalDate due = LocalDate.now().plusDays(1);
        jdbc.update("""
                INSERT INTO tasks
                    (business_id, course_id, area_id, title, needs_review, cycle_no,
                     base_date, offset_days, raw_date, due_date, shift_reasons, status, base_type)
                VALUES (?, ?, ?, ?, true, 0, ?, 0, ?, ?, '{}', 'TODO', 'START')
                """,
                businessId(), courseId, idOf("areas", "TAREA1"), title,
                Date.valueOf(due), Date.valueOf(due), Date.valueOf(due));
        return jdbc.queryForObject(
                "SELECT id FROM tasks WHERE course_id = ? AND title = ?",
                Long.class, courseId, title);
    }

    /** 오늘 정오에서 minutesAgo분 전에 남은 기록을 넣는다. */
    private Long insertLog(Long taskId, Long courseId, String action, String email,
                           int minutesAgo) {
        LocalDateTime at = LocalDate.now().atTime(12, 0).minusMinutes(minutesAgo);
        jdbc.update("""
                INSERT INTO completion_logs
                    (task_id, course_id, action, acted_as, actor_id, memo, created_at)
                VALUES (?, ?, ?, 'SELF', ?, NULL, ?)
                """, taskId, courseId, action, userId(email), Timestamp.valueOf(at));
        return jdbc.queryForObject("""
                SELECT max(id) FROM completion_logs WHERE task_id = ? AND action = ?
                """, Long.class, taskId, action);
    }

    private ResultActions feed(MockHttpSession session, String... params) throws Exception {
        var request = get("/api/completion-logs")
                .session(session)
                .param("businessId", String.valueOf(businessId()));
        for (int i = 0; i < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        return mockMvc.perform(request);
    }

    @Test
    @DisplayName("담당자는 403이다")
    void 담당자는_볼_수_없다() throws Exception {
        feed(assignee()).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("리더는 자기 조직 과정의 기록만 보고 관리자는 전부 본다")
    void 범위가_갈린다() throws Exception {
        Long mine = insertCourse("C-0001", "TORG1");
        Long other = insertCourse("C-0002", "TORG2");
        Long myTask = insertTask(mine, "내 조직 일");
        Long otherTask = insertTask(other, "다른 조직 일");
        insertLog(myTask, mine, "COMPLETE", "t-active@example.com", 10);
        insertLog(otherTask, other, "COMPLETE", "t-active@example.com", 5);

        feed(leader1())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].taskTitle").value("내 조직 일"));
        feed(admin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    @DisplayName("최신 기록이 먼저 나오고 처리한 사람 이름이 붙는다")
    void 최신순이다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long task = insertTask(course, "일");
        insertLog(task, course, "COMPLETE", "t-active@example.com", 30);
        insertLog(task, course, "CANCEL", "t-lead1@example.com", 10);

        feed(leader1())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].action").value("CANCEL"))
                .andExpect(jsonPath("$.items[0].actor.name").value("테스트리더1"))
                .andExpect(jsonPath("$.items[1].action").value("COMPLETE"));
    }

    @Test
    @DisplayName("action을 주지 않으면 다섯 가지가 모두 나오고 주면 그것만 나온다")
    void action으로_거른다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long task = insertTask(course, "일");
        insertLog(task, course, "COMPLETE", "t-active@example.com", 50);
        insertLog(task, course, "REVIEW", "t-lead1@example.com", 40);
        insertLog(task, course, "REVIEW_CANCEL", "t-lead1@example.com", 30);
        insertLog(task, course, "CANCEL", "t-lead1@example.com", 20);
        insertLog(task, course, "NOTE", "t-active@example.com", 10);

        feed(leader1()).andExpect(jsonPath("$.totalElements").value(5));
        feed(leader1(), "action", "CANCEL")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].action").value("CANCEL"));
        feed(leader1(), "action", "NOPE").andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("reviewState로 확인 대기와 확인 완료를 가른다")
    void 확인_상태로_거른다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long a = insertTask(course, "A 확인 대기");
        Long b = insertTask(course, "B 확인 완료");
        Long c = insertTask(course, "C 다시 완료");

        insertLog(a, course, "COMPLETE", "t-active@example.com", 90);

        insertLog(b, course, "COMPLETE", "t-active@example.com", 80);
        insertLog(b, course, "REVIEW", "t-lead1@example.com", 70);

        insertLog(c, course, "COMPLETE", "t-active@example.com", 60);
        insertLog(c, course, "CANCEL", "t-active@example.com", 50);
        insertLog(c, course, "COMPLETE", "t-active@example.com", 40);

        feed(leader1(), "reviewState", "PENDING")
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].taskTitle").value("C 다시 완료"))
                .andExpect(jsonPath("$.items[1].taskTitle").value("A 확인 대기"));
        feed(leader1(), "reviewState", "REVIEWED")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].taskTitle").value("B 확인 완료"));
        feed(leader1(), "reviewState", "WHATEVER").andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("확인이 필요 없는 할 일의 완료는 PENDING에 나오지 않는다")
    void 확인이_필요_없으면_대기에_없다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long needs = insertTask(course, "확인 필요");
        Long noNeed = insertTask(course, "확인 불필요");
        jdbc.update("UPDATE tasks SET needs_review = false WHERE id = ?", noNeed);
        insertLog(needs, course, "COMPLETE", "t-active@example.com", 20);
        insertLog(noNeed, course, "COMPLETE", "t-active@example.com", 10);

        feed(leader1(), "reviewState", "PENDING")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].taskTitle").value("확인 필요"));
    }

    @Test
    @DisplayName("reviewState에 완료가 아닌 action을 함께 주면 422다")
    void 확인_상태는_완료와만_쓴다() throws Exception {
        feed(leader1(), "reviewState", "PENDING", "action", "CANCEL")
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    @DisplayName("확인된 완료 기록에는 reviewedAt이 붙고 대기 중인 것에는 없다")
    void 확인_시각이_붙는다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long done = insertTask(course, "확인된 일");
        Long waiting = insertTask(course, "대기 일");
        insertLog(done, course, "COMPLETE", "t-active@example.com", 80);
        insertLog(done, course, "REVIEW", "t-lead1@example.com", 70);
        insertLog(waiting, course, "COMPLETE", "t-active@example.com", 20);

        feed(leader1(), "action", "COMPLETE")
                .andExpect(jsonPath("$.items[0].taskTitle").value("대기 일"))
                .andExpect(jsonPath("$.items[0].reviewedAt").doesNotExist())
                .andExpect(jsonPath("$.items[1].taskTitle").value("확인된 일"))
                .andExpect(jsonPath("$.items[1].reviewedAt").exists());
    }

    @Test
    @DisplayName("from과 to는 그날을 포함해 거른다")
    void 기간으로_거른다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long task = insertTask(course, "일");
        insertLog(task, course, "COMPLETE", "t-active@example.com", 10);
        insertLog(task, course, "NOTE", "t-active@example.com", 5);

        String today = LocalDate.now().toString();
        String yesterday = LocalDate.now().minusDays(1).toString();
        String tomorrow = LocalDate.now().plusDays(1).toString();

        feed(leader1(), "from", today, "to", today)
                .andExpect(jsonPath("$.totalElements").value(2));
        feed(leader1(), "to", yesterday)
                .andExpect(jsonPath("$.totalElements").value(0));
        feed(leader1(), "from", tomorrow)
                .andExpect(jsonPath("$.totalElements").value(0));
        feed(leader1(), "from", today, "to", yesterday)
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("과정을 지정하면 그 과정의 기록만 나온다")
    void 과정으로_거른다() throws Exception {
        Long first = insertCourse("C-0001", "TORG1");
        Long second = insertCourse("C-0002", "TORG1");
        insertLog(insertTask(first, "첫째"), first, "COMPLETE", "t-active@example.com", 10);
        insertLog(insertTask(second, "둘째"), second, "COMPLETE", "t-active@example.com", 5);

        feed(leader1(), "courseId", String.valueOf(first))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].taskTitle").value("첫째"));
    }

    @Test
    @DisplayName("보관한 과정의 기록은 빠진다")
    void 보관한_과정은_빠진다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long task = insertTask(course, "일");
        insertLog(task, course, "COMPLETE", "t-active@example.com", 10);
        jdbc.update("UPDATE courses SET archived_at = now(), archived_by = ? WHERE id = ?",
                userId("t-admin@example.com"), course);

        feed(admin()).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    @DisplayName("businessId가 숫자가 아니거나 size가 100을 넘으면 400이다")
    void 잘못된_조건은_400이다() throws Exception {
        mockMvc.perform(get("/api/completion-logs")
                        .session(admin())
                        .param("businessId", "abc"))
                .andExpect(status().isBadRequest());
        feed(admin(), "size", "101").andExpect(status().isBadRequest());
        feed(admin(), "page", "0").andExpect(status().isBadRequest());
    }
}