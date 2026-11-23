package com.axportal.home;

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

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HOM01 담당자 홈.
 *
 * 날짜는 오늘 기준 상대값이다. 임박 경계는 영업일이라 주마다 달라지므로, 내일 마감처럼
 * 어느 주에 돌려도 경계 안에 드는 값만 단언한다. 7일 이내는 경계와 겹칠 수 있어 뺀다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class AssigneeHomeTest {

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

    /** dueDate가 null이면 상시 업무로 넣는다. */
    private Long insertTask(Long courseId, String title, LocalDate dueDate) {
        Date due = dueDate == null ? null : Date.valueOf(dueDate);
        jdbc.update("""
                INSERT INTO tasks
                    (business_id, course_id, area_id, title, needs_review, cycle_no,
                     base_date, offset_days, raw_date, due_date, shift_reasons, status, base_type)
                VALUES (?, ?, ?, ?, false, 0, ?, 0, ?, ?, '{}', 'TODO', ?)
                """,
                businessId(), courseId, idOf("areas", "TAREA1"), title,
                due, due, due, dueDate == null ? "ALWAYS" : "START");
        Long id = jdbc.queryForObject(
                "SELECT id FROM tasks WHERE course_id = ? AND title = ?",
                Long.class, courseId, title);
        jdbc.update("INSERT INTO task_assignees (task_id, user_id) VALUES (?, ?)",
                id, userId("t-active@example.com"));
        // 앱은 과정 담당자에서 할 일 담당자를 만든다. 같은 상태로 맞춘다(HOM01은 둘 다 본다)
        jdbc.update("""
                INSERT INTO course_assignees (course_id, area_id, user_id)
                SELECT course_id, area_id, ? FROM tasks WHERE id = ?
                ON CONFLICT DO NOTHING
                """, userId("t-active@example.com"), id);
        return id;
    }

    private void complete(Long taskId) {
        jdbc.update("""
                UPDATE tasks SET status = 'DONE', completed_by = ?, completed_at = now()
                 WHERE id = ?
                """, userId("t-active@example.com"), taskId);
    }

    private ResultActions home(MockHttpSession session) throws Exception {
        return mockMvc.perform(get("/api/home/assignee")
                .session(session)
                .param("businessId", String.valueOf(businessId())));
    }

    @Test
    @DisplayName("마감 상태별 건수를 세고 완료한 일과 남의 일은 건수에서 뺀다")
    void 건수를_센다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        insertTask(course, "지난 일", LocalDate.now().minusDays(2));
        insertTask(course, "내일 일", LocalDate.now().plusDays(1));
        insertTask(course, "먼 일", LocalDate.now().plusDays(60));
        insertTask(course, "상시 일", null);
        Long done = insertTask(course, "끝낸 일", LocalDate.now().minusDays(5));
        complete(done);
        // 담당자가 아닌 할 일은 세지 않는다
        jdbc.update("""
                INSERT INTO tasks
                    (business_id, course_id, area_id, title, needs_review, cycle_no,
                     base_date, offset_days, raw_date, due_date, shift_reasons, status, base_type)
                VALUES (?, ?, ?, '남의 일', false, 0, ?, 0, ?, ?, '{}', 'TODO', 'START')
                """,
                businessId(), course, idOf("areas", "TAREA2"),
                Date.valueOf(LocalDate.now().minusDays(3)),
                Date.valueOf(LocalDate.now().minusDays(3)),
                Date.valueOf(LocalDate.now().minusDays(3)));

        home(assignee())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.overdue").value(1))
                .andExpect(jsonPath("$.counts.dueSoon").value(1))
                .andExpect(jsonPath("$.counts.noDue").value(1));
    }

    @Test
    @DisplayName("과정별 진행은 상시 업무를 빼고 센다")
    void 과정별_진행이다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        insertTask(course, "지난 일", LocalDate.now().minusDays(2));
        insertTask(course, "내일 일", LocalDate.now().plusDays(1));
        insertTask(course, "상시 일", null);
        complete(insertTask(course, "끝낸 일", LocalDate.now().minusDays(5)));

        home(assignee())
                .andExpect(jsonPath("$.courses.length()").value(1))
                .andExpect(jsonPath("$.courses[0].id").value(String.valueOf(course)))
                .andExpect(jsonPath("$.courses[0].name").value("예시 과정 C-0001"))
                .andExpect(jsonPath("$.courses[0].total").value(3))
                .andExpect(jsonPath("$.courses[0].done").value(1))
                .andExpect(jsonPath("$.courses[0].overdue").value(1));
    }

    @Test
    @DisplayName("지연이 많은 과정이 먼저 나온다")
    void 지연이_많은_과정이_먼저다() throws Exception {
        Long calm = insertCourse("C-0001", "TORG1");
        Long late = insertCourse("C-0002", "TORG1");
        insertTask(calm, "여유", LocalDate.now().plusDays(20));
        insertTask(late, "지연", LocalDate.now().minusDays(1));

        home(assignee())
                .andExpect(jsonPath("$.courses[0].id").value(String.valueOf(late)))
                .andExpect(jsonPath("$.courses[1].id").value(String.valueOf(calm)));
    }

    @Test
    @DisplayName("보관한 과정은 건수와 과정 목록에서 빠진다")
    void 보관한_과정은_빠진다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        insertTask(course, "지난 일", LocalDate.now().minusDays(2));
        jdbc.update("UPDATE courses SET archived_at = now(), archived_by = ? WHERE id = ?",
                userId("t-admin@example.com"), course);

        home(assignee())
                .andExpect(jsonPath("$.counts.overdue").value(0))
                .andExpect(jsonPath("$.courses.length()").value(0));
    }

    @Test
    @DisplayName("할 일이 없으면 모두 0이고 과정 목록은 비어 있다")
    void 비어_있다() throws Exception {
        home(assignee())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.overdue").value(0))
                .andExpect(jsonPath("$.counts.dueSoon").value(0))
                .andExpect(jsonPath("$.counts.dueWithin7Days").value(0))
                .andExpect(jsonPath("$.counts.noDue").value(0))
                .andExpect(jsonPath("$.courses.length()").value(0));
    }

    @Test
    @DisplayName("businessId가 숫자가 아니면 400이다")
    void 잘못된_조건은_400이다() throws Exception {
        mockMvc.perform(get("/api/home/assignee")
                        .session(assignee())
                        .param("businessId", "abc"))
                .andExpect(status().isBadRequest());
    }
}