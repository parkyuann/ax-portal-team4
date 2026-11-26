package com.axportal.task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
 * 리더·담당자의 조회·처리 범위(#122).
 *
 * 운영 측 질의응답 16번(11/4 최종)의 리더 범위 표, 15번(폐쇄 조직은 다른 조직 리더도
 * 확인), 11/6 답변(담당자의 다른 영역 열람은 보는 사람 영역의 설정을 따른다)을 그대로
 * 옮긴다. 이 표가 바뀌면 운영 측 답변이 바뀐 것이다.
 *
 * 픽스처(permission-fixture.sql)의 사람
 *   t-arealead  영역 1 리더, 소속 조직 1
 *   t-lead1     조직 1 리더
 *   t-lead2     조직 2 리더
 *   t-active    담당자, 조직 1
 *
 * 볼 수 없는 할 일은 403이다. 과정 상세(CRS02)가 범위 밖을 403으로 두는 것과 맞춘다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class ScopeByAreaTest {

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

    private MockHttpSession areaLeader() throws Exception {
        return login("t-arealead@example.com", "테스트영역리더");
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

    /** 확인할 수 있는 상태(완료 + 확인 필요)로 넣는다. */
    private Long insertDoneTask(Long courseId, String title, String areaCode) {
        Long taskId = insertTask(courseId, title, areaCode);
        jdbc.update("""
                UPDATE tasks SET needs_review = true, status = 'DONE',
                                 completed_by = ?, completed_at = now()
                 WHERE id = ?
                """, userId("t-active@example.com"), taskId);
        return taskId;
    }

    private Long insertTask(Long courseId, String title, String areaCode) {
        Date due = Date.valueOf(LocalDate.now().plusDays(3));
        jdbc.update("""
                INSERT INTO tasks
                    (business_id, course_id, area_id, title, needs_review, cycle_no,
                     base_date, offset_days, raw_date, due_date, shift_reasons, status, base_type)
                VALUES (?, ?, ?, ?, false, 0, ?, 0, ?, ?, '{}', 'TODO', 'START')
                """,
                businessId(), courseId, idOf("areas", areaCode), title, due, due, due);
        return jdbc.queryForObject(
                "SELECT id FROM tasks WHERE course_id = ? AND title = ?",
                Long.class, courseId, title);
    }

    private void assignCourse(Long courseId, String areaCode, String email) {
        jdbc.update("INSERT INTO course_assignees (course_id, area_id, user_id) VALUES (?, ?, ?)",
                courseId, idOf("areas", areaCode), userId(email));
    }

    private void assignTask(Long taskId, String email) {
        jdbc.update("INSERT INTO task_assignees (task_id, user_id) VALUES (?, ?)",
                taskId, userId(email));
    }

    private void closeOrgUnit(String orgCode) {
        // 컬럼 이름은 is_public이지만 뜻은 운영이 끝난 조직이다
        jdbc.update("UPDATE org_units SET is_public = true WHERE code = ?", orgCode);
    }

    private void allowCrossAreaRead(String areaCode) {
        jdbc.update("UPDATE areas SET allow_cross_area_read = true WHERE code = ?", areaCode);
    }

    private ResultActions detail(MockHttpSession session, Long taskId) throws Exception {
        return mockMvc.perform(get("/api/tasks/" + taskId).session(session));
    }

    private ResultActions courseTasks(MockHttpSession session, Long courseId) throws Exception {
        return mockMvc.perform(get("/api/courses/" + courseId + "/tasks").session(session));
    }

    private ResultActions review(MockHttpSession session, Long taskId) throws Exception {
        int version = jdbc.queryForObject(
                "SELECT version FROM tasks WHERE id = ?", Integer.class, taskId);
        return mockMvc.perform(post("/api/tasks/" + taskId + "/review")
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":" + version + "}")
                .with(csrf()));
    }

    // =====================================================
    // A. 영역 리더 (질의응답 16번)
    // =====================================================

    @Test
    @DisplayName("영역 리더: 소속 조직의 자기 영역 할 일은 보고 확인한다")
    void 영역_리더_소속_조직_자기_영역() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long task = insertDoneTask(course, "조직1 영역1", "TAREA1");
        MockHttpSession session = areaLeader();

        detail(session, task)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.task.permissions.canReview").value(true));
        review(session, task).andExpect(status().isOk());
    }

    @Test
    @DisplayName("영역 리더: 소속 조직의 다른 영역 할 일은 보기만 한다")
    void 영역_리더_소속_조직_다른_영역은_보기만() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long task = insertDoneTask(course, "조직1 영역2", "TAREA2");
        MockHttpSession session = areaLeader();

        courseTasks(session, course)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].permissions.canReview").value(false));
        review(session, task).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("영역 리더: 다른 조직의 자기 영역 할 일은 보고 확인한다. 같은 과정의 다른 영역은 안 보인다")
    void 영역_리더_다른_조직_자기_영역() throws Exception {
        Long course = insertCourse("C-0002", "TORG2");
        Long mine = insertDoneTask(course, "조직2 영역1", "TAREA1");
        Long other = insertDoneTask(course, "조직2 영역2", "TAREA2");
        MockHttpSession session = areaLeader();

        mockMvc.perform(get("/api/courses").session(session)
                        .param("businessId", String.valueOf(businessId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].externalKey").value("C-0002"));
        mockMvc.perform(get("/api/courses/" + course).session(session))
                .andExpect(status().isOk());
        courseTasks(session, course)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].title").value("조직2 영역1"))
                .andExpect(jsonPath("$.items[0].permissions.canReview").value(true));
        review(session, mine).andExpect(status().isOk());

        detail(session, other).andExpect(status().isForbidden());
        review(session, other).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("영역 리더: 다른 조직의 다른 영역만 있는 과정은 보이지 않는다")
    void 영역_리더_다른_조직_다른_영역() throws Exception {
        Long course = insertCourse("C-0002", "TORG2");
        insertDoneTask(course, "조직2 영역2", "TAREA2");
        MockHttpSession session = areaLeader();

        mockMvc.perform(get("/api/courses").session(session)
                        .param("businessId", String.valueOf(businessId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        courseTasks(session, course).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("영역 리더: 폐쇄 조직의 과정은 영역과 관계없이 보고 확인한다")
    void 영역_리더_폐쇄_조직() throws Exception {
        Long course = insertCourse("C-0002", "TORG2");
        Long task = insertDoneTask(course, "폐쇄 조직 영역2", "TAREA2");
        closeOrgUnit("TORG2");
        MockHttpSession session = areaLeader();

        detail(session, task)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.task.permissions.canReview").value(true));
        review(session, task).andExpect(status().isOk());
    }

    // =====================================================
    // A. 조직 리더 (질의응답 15·16번)
    // =====================================================

    @Test
    @DisplayName("조직 리더: 자기 조직 할 일은 영역과 관계없이 보고 확인한다")
    void 조직_리더_자기_조직() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long task = insertDoneTask(course, "조직1 영역2", "TAREA2");

        review(leader1(), task).andExpect(status().isOk());
    }

    @Test
    @DisplayName("조직 리더: 다른 조직 할 일은 보이지 않는다")
    void 조직_리더_다른_조직() throws Exception {
        Long course = insertCourse("C-0002", "TORG2");
        Long task = insertDoneTask(course, "조직2 영역1", "TAREA1");
        MockHttpSession session = leader1();

        detail(session, task).andExpect(status().isForbidden());
        review(session, task).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("조직 리더: 폐쇄 조직의 과정은 다른 조직이어도 보고 확인한다")
    void 조직_리더_폐쇄_조직() throws Exception {
        Long course = insertCourse("C-0002", "TORG2");
        Long task = insertDoneTask(course, "폐쇄 조직 일", "TAREA1");
        closeOrgUnit("TORG2");
        MockHttpSession session = leader1();

        courseTasks(session, course)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].permissions.canReview").value(true));
        review(session, task).andExpect(status().isOk());
    }

    @Test
    @DisplayName("조직 리더와 영역 리더를 함께 가지면 두 범위를 합친다")
    void 두_역할은_합친다() throws Exception {
        // t-lead2는 조직 2 리더다. 영역 1 리더 역할을 더한다
        jdbc.update("""
                INSERT INTO user_roles (user_id, role, scope_type, scope_area_id)
                VALUES (?, 'LEADER', 'AREA', ?)
                """, userId("t-lead2@example.com"), idOf("areas", "TAREA1"));
        Long own = insertCourse("C-0002", "TORG2");
        Long ownTask = insertDoneTask(own, "조직2 영역2", "TAREA2");
        Long other = insertCourse("C-0001", "TORG1");
        Long areaTask = insertDoneTask(other, "조직1 영역1", "TAREA1");
        Long hidden = insertDoneTask(other, "조직1 영역2", "TAREA2");
        MockHttpSession session = leader2();

        review(session, ownTask).andExpect(status().isOk());
        review(session, areaTask).andExpect(status().isOk());
        detail(session, hidden).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("리더 홈과 처리 기록 피드도 같은 범위를 쓴다")
    void 홈과_피드도_같은_범위() throws Exception {
        Long own = insertCourse("C-0001", "TORG1");
        Long otherOrg = insertCourse("C-0002", "TORG2");
        Long ownOrgOtherArea = insertDoneTask(own, "조직1 영역2", "TAREA2");
        Long otherOrgMyArea = insertDoneTask(otherOrg, "조직2 영역1", "TAREA1");
        Long hidden = insertDoneTask(otherOrg, "조직2 영역2", "TAREA2");
        for (Long[] row : new Long[][] {{ownOrgOtherArea, own}, {otherOrgMyArea, otherOrg},
                {hidden, otherOrg}}) {
            jdbc.update("""
                    INSERT INTO completion_logs (task_id, course_id, action, acted_as, actor_id)
                    VALUES (?, ?, 'COMPLETE', 'SELF', ?)
                    """, row[0], row[1], userId("t-active@example.com"));
        }
        MockHttpSession session = areaLeader();

        mockMvc.perform(get("/api/home/leader").session(session)
                        .param("businessId", String.valueOf(businessId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.total").value(2));
        mockMvc.perform(get("/api/completion-logs").session(session)
                        .param("businessId", String.valueOf(businessId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    // =====================================================
    // B. 담당자의 다른 영역 열람 (11/6 답변)
    // =====================================================

    @Test
    @DisplayName("다른 영역 열람이 꺼진 영역의 담당자는 맡은 과정에서도 자기 영역 할 일만 본다")
    void 열람_꺼진_영역_담당자() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long mine = insertTask(course, "영역1 일", "TAREA1");
        Long other = insertTask(course, "영역2 일", "TAREA2");
        assignTask(mine, "t-active@example.com");
        assignCourse(course, "TAREA1", "t-active@example.com");
        MockHttpSession session = assignee();

        courseTasks(session, course)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].title").value("영역1 일"));
        detail(session, other).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/tasks/my").session(session)
                        .param("businessId", String.valueOf(businessId()))
                        .param("scope", "ALL_AREAS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    @DisplayName("다른 영역 열람이 켜진 영역의 담당자는 같은 과정의 다른 영역을 보기만 한다")
    void 열람_켜진_영역_담당자() throws Exception {
        allowCrossAreaRead("TAREA1");
        Long course = insertCourse("C-0001", "TORG1");
        Long mine = insertTask(course, "영역1 일", "TAREA1");
        Long other = insertTask(course, "영역2 일", "TAREA2");
        assignTask(mine, "t-active@example.com");
        assignCourse(course, "TAREA1", "t-active@example.com");
        MockHttpSession session = assignee();

        courseTasks(session, course)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
        detail(session, other)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.task.permissions.canComplete").value(false));
        mockMvc.perform(post("/api/tasks/" + other + "/complete")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":1}")
                        .with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("열람이 켜진 영역과 꺼진 영역을 함께 맡으면 켜진 쪽을 따라 과정 전체를 보기만 한다")
    void 켜진_영역과_꺼진_영역을_함께_맡은_담당자() throws Exception {
        jdbc.update("""
                INSERT INTO areas (business_id, code, name, display_order, active, allow_cross_area_read)
                VALUES (?, 'TAREA3', '테스트 영역 3', 3, true, false)
                """, businessId());
        allowCrossAreaRead("TAREA2");
        Long course = insertCourse("C-0001", "TORG1");
        Long mine = insertTask(course, "영역1 일", "TAREA1");
        insertTask(course, "영역2 일", "TAREA2");
        Long third = insertTask(course, "영역3 일", "TAREA3");
        assignTask(mine, "t-active@example.com");
        assignCourse(course, "TAREA1", "t-active@example.com");
        assignCourse(course, "TAREA2", "t-active@example.com");
        MockHttpSession session = assignee();

        courseTasks(session, course)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));
        detail(session, third)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.task.permissions.canComplete").value(false));
        myTasks(session, "ALL_AREAS").andExpect(jsonPath("$.totalElements").value(3));
        myTasks(session, null).andExpect(jsonPath("$.totalElements").value(1));
    }

    // =====================================================
    // C. 담당자 목록·홈과 상세가 같은 범위를 쓴다
    // =====================================================

    private ResultActions myTasks(MockHttpSession session, String scope) throws Exception {
        var request = get("/api/tasks/my").session(session)
                .param("businessId", String.valueOf(businessId()));
        if (scope != null) {
            request.param("scope", scope);
        }
        return mockMvc.perform(request).andExpect(status().isOk());
    }

    private ResultActions assigneeHome(MockHttpSession session) throws Exception {
        return mockMvc.perform(get("/api/home/assignee").session(session)
                        .param("businessId", String.valueOf(businessId())))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("담당자: 폐쇄 조직 과정의 할 일은 배정돼 있어도 목록·홈·상세에 나오지 않는다")
    void 담당자_폐쇄_조직_할_일() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long task = insertTask(course, "폐쇄 조직 일", "TAREA1");
        assignTask(task, "t-active@example.com");
        assignCourse(course, "TAREA1", "t-active@example.com");
        closeOrgUnit("TORG1");
        MockHttpSession session = assignee();

        myTasks(session, null).andExpect(jsonPath("$.totalElements").value(0));
        myTasks(session, "ALL_AREAS").andExpect(jsonPath("$.totalElements").value(0));
        assigneeHome(session).andExpect(jsonPath("$.courses.length()").value(0));
        detail(session, task).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("리더 역할을 함께 가진 담당자는 폐쇄 조직 과정의 자기 할 일이 보인다")
    void 리더를_겸한_담당자_폐쇄_조직_할_일() throws Exception {
        jdbc.update("""
                INSERT INTO user_roles (user_id, role, scope_type, scope_area_id)
                VALUES (?, 'LEADER', 'AREA', ?)
                """, userId("t-active@example.com"), idOf("areas", "TAREA2"));
        Long course = insertCourse("C-0001", "TORG1");
        Long task = insertTask(course, "폐쇄 조직 일", "TAREA1");
        assignTask(task, "t-active@example.com");
        assignCourse(course, "TAREA1", "t-active@example.com");
        closeOrgUnit("TORG1");
        MockHttpSession session = assignee();

        myTasks(session, null).andExpect(jsonPath("$.totalElements").value(1));
        assigneeHome(session).andExpect(jsonPath("$.courses.length()").value(1));
        detail(session, task).andExpect(status().isOk());
    }

    @Test
    @DisplayName("과정 담당자에서 빠지면 끝난 할 일도 목록·홈에 나오지 않는다. 상세가 403인 것과 맞춘다")
    void 담당자_교체_뒤_끝난_할_일() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long done = insertDoneTask(course, "끝난 일", "TAREA1");
        assignTask(done, "t-active@example.com");
        assignCourse(course, "TAREA1", "t-active@example.com");
        MockHttpSession session = assignee();
        myTasks(session, null).andExpect(jsonPath("$.totalElements").value(1));

        int version = jdbc.queryForObject(
                "SELECT version FROM courses WHERE id = ?", Integer.class, course);
        mockMvc.perform(patch("/api/admin/courses/" + course)
                        .session(login("t-admin@example.com", "테스트관리자"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assignees\":[],\"version\":%d}".formatted(version))
                        .with(csrf()))
                .andExpect(status().isOk());
        // 끝난 할 일의 담당자 행은 교체 뒤에도 남는다(미완료만 따라 바뀐다)
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM task_assignees WHERE task_id = ?", Integer.class, done))
                .isEqualTo(1);

        myTasks(session, null).andExpect(jsonPath("$.totalElements").value(0));
        assigneeHome(session).andExpect(jsonPath("$.courses.length()").value(0));
        detail(session, done).andExpect(status().isForbidden());
    }

    // =====================================================
    // D. 영역 리더의 완료 취소(TSK05)도 처리 범위를 따른다
    // =====================================================

    private ResultActions cancel(MockHttpSession session, Long taskId) throws Exception {
        int version = jdbc.queryForObject(
                "SELECT version FROM tasks WHERE id = ?", Integer.class, taskId);
        return mockMvc.perform(post("/api/tasks/" + taskId + "/cancel")
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"memo\":\"다시 확인이 필요합니다\",\"version\":%d}".formatted(version))
                .with(csrf()));
    }

    @Test
    @DisplayName("영역 리더: 담당자가 끝낸 할 일의 완료 취소는 자기 영역만 된다")
    void 영역_리더_완료_취소_범위() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long own = insertDoneTask(course, "조직1 영역1", "TAREA1");
        Long other = insertDoneTask(course, "조직1 영역2", "TAREA2");
        MockHttpSession session = areaLeader();

        cancel(session, other).andExpect(status().isForbidden());
        cancel(session, own).andExpect(status().isOk());
    }
}
