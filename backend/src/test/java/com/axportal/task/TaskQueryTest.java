package com.axportal.task;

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
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * TSK01 내 할 일, TSK02 과정별 할 일, TSK03 상세.
 *
 * 할 일은 등록 API를 거치지 않고 직접 넣는다. 과정 등록을 타면 템플릿 상태에 따라
 * 결과가 달라져 조회와 상관없는 이유로 깨진다.
 *
 * 날짜는 오늘 기준 상대값으로 둔다. 고정 날짜로 쓰면 날이 바뀔 때 깨진다.
 * DUE_SOON 경계는 영업일이라 주마다 달라지므로, 내일 마감처럼 어느 주에 돌려도
 * 경계 안에 드는 값만 단언한다. WITHIN_7_DAYS는 그 경계와 겹칠 수 있어 빼 둔다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class TaskQueryTest {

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

    private MockHttpSession leader2() throws Exception {
        return login("t-lead2@example.com", "테스트리더2");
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
    private Long insertTask(Long courseId, String title, LocalDate dueDate, String areaCode) {
        Date due = dueDate == null ? null : Date.valueOf(dueDate);
        jdbc.update("""
                INSERT INTO tasks
                    (business_id, course_id, area_id, title, needs_review, cycle_no,
                     base_date, offset_days, raw_date, due_date, shift_reasons, status, base_type)
                VALUES (?, ?, ?, ?, false, 0, ?, 0, ?, ?, '{}', 'TODO', ?)
                """,
                businessId(), courseId, idOf("areas", areaCode), title,
                due, due, due, dueDate == null ? "ALWAYS" : "START");
        return jdbc.queryForObject(
                "SELECT id FROM tasks WHERE course_id = ? AND title = ?",
                Long.class, courseId, title);
    }

    private void assignCourse(Long courseId, String areaCode, String email) {
        jdbc.update("""
                INSERT INTO course_assignees (course_id, area_id, user_id) VALUES (?, ?, ?)
                ON CONFLICT DO NOTHING
                """, courseId, idOf("areas", areaCode), userId(email));
    }

    private void assignTask(Long taskId, String email) {
        jdbc.update("INSERT INTO task_assignees (task_id, user_id) VALUES (?, ?)",
                taskId, userId(email));
        // 앱은 과정 담당자에서 할 일 담당자를 만든다. 같은 상태로 맞춘다(TSK01은 둘 다 본다)
        jdbc.update("""
                INSERT INTO course_assignees (course_id, area_id, user_id)
                SELECT course_id, area_id, ? FROM tasks WHERE id = ?
                ON CONFLICT DO NOTHING
                """, userId(email), taskId);
    }

    private void complete(Long taskId, String email) {
        jdbc.update("""
                UPDATE tasks SET status = 'DONE', completed_by = ?, completed_at = now()
                 WHERE id = ?
                """, userId(email), taskId);
    }

    /** 이력을 직접 넣는다. 처리 API는 다음 묶음이라 아직 없다. */
    private void insertLog(Long taskId, Long courseId, String action, String email,
                           LocalDateTime createdAt) {
        jdbc.update("""
                INSERT INTO completion_logs
                    (task_id, course_id, action, acted_as, actor_id, memo, created_at)
                VALUES (?, ?, ?, 'SELF', ?, NULL, ?)
                """, taskId, courseId, action, userId(email), Timestamp.valueOf(createdAt));
    }

    private org.springframework.test.web.servlet.ResultActions myTasks(MockHttpSession session)
            throws Exception {
        return mockMvc.perform(get("/api/tasks/my")
                .session(session)
                .param("businessId", String.valueOf(businessId())));
    }

    // =====================================================
    // TSK01 내 할 일
    // =====================================================

    @Test
    @DisplayName("담당자로 걸린 할 일만 나온다")
    void 내_할_일만_나온다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long mine = insertTask(courseId, "내 일", LocalDate.now().plusDays(1), "TAREA1");
        insertTask(courseId, "남의 일", LocalDate.now().plusDays(1), "TAREA2");
        assignTask(mine, "t-active@example.com");

        myTasks(assignee())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].title").value("내 일"));
    }

    @Test
    @DisplayName("기간(from, to)과 상태를 함께 주어도 조회되고 범위 밖은 제외된다")
    void 기간과_상태를_함께_주어_조회한다() throws Exception {
        LocalDate due = LocalDate.now().plusDays(1);
        Long courseId = insertCourse("C-0001", "TORG1");
        Long mine = insertTask(courseId, "내 일", due, "TAREA1");
        assignTask(mine, "t-active@example.com");
        MockHttpSession session = assignee();

        mockMvc.perform(get("/api/tasks/my")
                        .session(session)
                        .param("businessId", String.valueOf(businessId()))
                        .param("status", "TODO")
                        .param("from", due.toString())
                        .param("to", due.toString())
                        .param("page", "1")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        LocalDate later = due.plusDays(5);
        mockMvc.perform(get("/api/tasks/my")
                        .session(session)
                        .param("businessId", String.valueOf(businessId()))
                        .param("status", "TODO")
                        .param("from", later.toString())
                        .param("to", later.toString())
                        .param("page", "1")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    @DisplayName("scope를 ALL_AREAS로 주면 다른 영역 열람이 켜진 영역의 담당자는 배정된 과정의 다른 영역도 본다")
    void 전체_영역으로_넓힌다() throws Exception {
        // 운영 측 11/6 답변: 보는 사람 영역의 설정을 따른다. 꺼진 경우는 ScopeByAreaTest
        jdbc.update("UPDATE areas SET allow_cross_area_read = true WHERE code = 'TAREA1'");
        Long courseId = insertCourse("C-0001", "TORG1");
        Long mine = insertTask(courseId, "내 일", LocalDate.now().plusDays(1), "TAREA1");
        insertTask(courseId, "다른 영역 일", LocalDate.now().plusDays(1), "TAREA2");
        assignTask(mine, "t-active@example.com");
        assignCourse(courseId, "TAREA1", "t-active@example.com");

        mockMvc.perform(get("/api/tasks/my")
                        .session(assignee())
                        .param("businessId", String.valueOf(businessId()))
                        .param("scope", "ALL_AREAS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    @DisplayName("보관한 과정의 할 일은 빠진다")
    void 보관한_과정은_빠진다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "내 일", LocalDate.now().plusDays(1), "TAREA1");
        assignTask(taskId, "t-active@example.com");
        jdbc.update("UPDATE courses SET archived_at = now(), archived_by = ? WHERE id = ?",
                userId("t-admin@example.com"), courseId);

        myTasks(assignee())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    @DisplayName("마감이 빠른 순으로 나오고 상시 업무는 뒤로 간다")
    void 마감순으로_정렬한다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long always = insertTask(courseId, "상시 업무", null, "TAREA1");
        Long later = insertTask(courseId, "나중 일", LocalDate.now().plusDays(30), "TAREA1");
        Long sooner = insertTask(courseId, "급한 일", LocalDate.now().plusDays(1), "TAREA1");
        assignTask(always, "t-active@example.com");
        assignTask(later, "t-active@example.com");
        assignTask(sooner, "t-active@example.com");

        myTasks(assignee())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].title").value("급한 일"))
                .andExpect(jsonPath("$.items[1].title").value("나중 일"))
                .andExpect(jsonPath("$.items[2].title").value("상시 업무"));
    }

    @Test
    @DisplayName("기한이 지난 것만 거를 수 있다")
    void 기한_지남으로_거른다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long overdue = insertTask(courseId, "지난 일", LocalDate.now().minusDays(10), "TAREA1");
        Long normal = insertTask(courseId, "먼 일", LocalDate.now().plusDays(60), "TAREA1");
        assignTask(overdue, "t-active@example.com");
        assignTask(normal, "t-active@example.com");

        mockMvc.perform(get("/api/tasks/my")
                        .session(assignee())
                        .param("businessId", String.valueOf(businessId()))
                        .param("deadlineState", "OVERDUE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].title").value("지난 일"))
                .andExpect(jsonPath("$.items[0].deadlineState").value("OVERDUE"));
    }

    @Test
    @DisplayName("마감 없는 상시 업무는 NO_DUE다")
    void 상시_업무는_NO_DUE다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "상시 업무", null, "TAREA1");
        assignTask(taskId, "t-active@example.com");

        myTasks(assignee())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].deadlineState").value("NO_DUE"))
                .andExpect(jsonPath("$.items[0].dueDate").doesNotExist());
    }

    @Test
    @DisplayName("완료한 할 일은 늦었어도 NORMAL이다")
    void 완료_건은_NORMAL이다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "지난 일", LocalDate.now().minusDays(10), "TAREA1");
        assignTask(taskId, "t-active@example.com");
        complete(taskId, "t-active@example.com");

        myTasks(assignee())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].deadlineState").value("NORMAL"));
    }

    @Test
    @DisplayName("정의되지 않은 scope는 400이다")
    void 잘못된_scope는_거부한다() throws Exception {
        mockMvc.perform(get("/api/tasks/my")
                        .session(assignee())
                        .param("businessId", String.valueOf(businessId()))
                        .param("scope", "FOO"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
    }

    @Test
    @DisplayName("상시 업무에는 완료 버튼을 주지 않는다")
    void 상시_업무는_완료할_수_없다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long always = insertTask(courseId, "상시 업무", null, "TAREA1");
        Long dated = insertTask(courseId, "마감 있는 일", LocalDate.now().plusDays(1), "TAREA1");
        assignTask(always, "t-active@example.com");
        assignTask(dated, "t-active@example.com");

        myTasks(assignee())
                .andExpect(status().isOk())
                // 마감 있는 일이 먼저 나온다
                .andExpect(jsonPath("$.items[0].permissions.canComplete").value(true))
                .andExpect(jsonPath("$.items[1].permissions.canComplete").value(false));
    }

    // =====================================================
    // TSK02 과정별 할 일
    // =====================================================

    @Test
    @DisplayName("리더는 자기 조직 과정의 모든 영역 할 일을 본다")
    void 과정의_모든_영역이_나온다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        insertTask(courseId, "영역1 일", LocalDate.now().plusDays(1), "TAREA1");
        insertTask(courseId, "영역2 일", LocalDate.now().plusDays(2), "TAREA2");
        insertTask(courseId, "상시 업무", null, "TAREA1");

        mockMvc.perform(get("/api/courses/" + courseId + "/tasks").session(leader1()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));
    }

    @Test
    @DisplayName("영역으로 거를 수 있다")
    void 영역으로_거른다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        insertTask(courseId, "영역1 일", LocalDate.now().plusDays(1), "TAREA1");
        insertTask(courseId, "영역2 일", LocalDate.now().plusDays(2), "TAREA2");

        mockMvc.perform(get("/api/courses/" + courseId + "/tasks")
                        .session(leader1())
                        .param("areaId", String.valueOf(idOf("areas", "TAREA2"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].title").value("영역2 일"));
    }

    @Test
    @DisplayName("범위 밖 과정의 할 일은 막는다")
    void 범위_밖_과정은_막는다() throws Exception {
        Long courseId = insertCourse("C-0002", "TORG2");
        insertTask(courseId, "남의 조직 일", LocalDate.now().plusDays(1), "TAREA1");

        mockMvc.perform(get("/api/courses/" + courseId + "/tasks").session(leader1()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("다른 조직 리더도 폐쇄 조직 과정의 할 일을 보고 확인한다")
    void 폐쇄_조직은_다른_조직_리더도_확인한다() throws Exception {
        Long courseId = insertCourse("C-0002", "TORG2");
        Long taskId = insertTask(courseId, "확인 필요한 일", LocalDate.now().minusDays(1), "TAREA1");
        jdbc.update("UPDATE tasks SET needs_review = true WHERE id = ?", taskId);
        complete(taskId, "t-active@example.com");
        jdbc.update("UPDATE org_units SET is_public = true WHERE code = 'TORG2'");

        // 조직 2 리더는 자기 조직이라 확인할 수 있다
        mockMvc.perform(get("/api/courses/" + courseId + "/tasks").session(leader2()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].permissions.canReview").value(true));

        // 조직 1 리더도 확인한다. 질의응답 15번이 명세 TSK06의 "확인 금지"보다 우선한다
        mockMvc.perform(get("/api/courses/" + courseId + "/tasks").session(leader1()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].permissions.canReview").value(true));
    }

    // =====================================================
    // TSK03 상세
    // =====================================================

    @Test
    @DisplayName("상세에 원래 날짜와 당긴 사유가 담긴다")
    void 상세에_당김_사유가_담긴다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "내 일", LocalDate.now().plusDays(1), "TAREA1");
        jdbc.update("UPDATE tasks SET shift_reasons = '{SUNDAY,SATURDAY}' WHERE id = ?", taskId);

        mockMvc.perform(get("/api/tasks/" + taskId).session(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.task.title").value("내 일"))
                .andExpect(jsonPath("$.task.rawDate").exists())
                .andExpect(jsonPath("$.task.shiftReasons[0]").value("SUNDAY"))
                .andExpect(jsonPath("$.task.shiftReasons[1]").value("SATURDAY"));
    }

    @Test
    @DisplayName("이력이 오래된 것부터 담기고 확인 시각이 완료에 붙는다")
    void 이력에_확인_시각이_붙는다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "내 일", LocalDate.now().plusDays(1), "TAREA1");
        LocalDateTime base = LocalDateTime.now().minusDays(1);
        insertLog(taskId, courseId, "COMPLETE", "t-active@example.com", base);
        insertLog(taskId, courseId, "REVIEW", "t-lead1@example.com", base.plusHours(1));

        mockMvc.perform(get("/api/tasks/" + taskId).session(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logs[0].action").value("COMPLETE"))
                .andExpect(jsonPath("$.logs[0].actor.name").value("테스트활성1"))
                .andExpect(jsonPath("$.logs[0].reviewedAt").exists())
                .andExpect(jsonPath("$.logs[1].action").value("REVIEW"))
                .andExpect(jsonPath("$.logs[1].reviewedAt").doesNotExist());
    }

    @Test
    @DisplayName("완료를 취소하면 그 완료의 확인 시각은 비워 보여 준다")
    void 취소하면_확인_시각이_비워진다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "내 일", LocalDate.now().plusDays(1), "TAREA1");
        LocalDateTime base = LocalDateTime.now().minusDays(1);
        insertLog(taskId, courseId, "COMPLETE", "t-active@example.com", base);
        insertLog(taskId, courseId, "REVIEW", "t-lead1@example.com", base.plusHours(1));
        insertLog(taskId, courseId, "CANCEL", "t-lead1@example.com", base.plusHours(2));

        mockMvc.perform(get("/api/tasks/" + taskId).session(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.logs.length()").value(3))
                .andExpect(jsonPath("$.logs[0].reviewedAt").doesNotExist());
    }

    @Test
    @DisplayName("범위 밖 할 일의 상세는 막는다")
    void 범위_밖_상세는_막는다() throws Exception {
        Long courseId = insertCourse("C-0002", "TORG2");
        Long taskId = insertTask(courseId, "남의 조직 일", LocalDate.now().plusDays(1), "TAREA1");

        mockMvc.perform(get("/api/tasks/" + taskId).session(leader1()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("없는 할 일은 404다")
    void 없는_할_일은_404다() throws Exception {
        mockMvc.perform(get("/api/tasks/999999").session(admin()))
                .andExpect(status().isNotFound());
    }
}