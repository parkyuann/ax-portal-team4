package com.axportal.task;

import jakarta.persistence.EntityManager;
import com.axportal.task.domain.TaskStatus;
import java.sql.Date;
import java.time.LocalDate;
import java.time.OffsetDateTime;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * TSK04 완료, TSK05 완료 취소, TSK06 리더 확인.
 *
 * 픽스처의 등급은 이렇다. t-active 담당자(1), t-lead1·t-lead2 리더(2), t-admin 관리자(3).
 * 조직은 t-lead1과 t-active가 조직 1, t-lead2가 조직 2다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class TaskCommandTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired TaskRepository taskRepository;

    /** jdbc로 행을 고친 뒤 부른다. 1차 캐시에 남은 옛 엔티티를 비워 DB에서 다시 읽게 한다. */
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

    private Long insertCourse(String externalKey, String orgCode) {
        jdbc.update("""
                INSERT INTO courses
                    (business_id, external_key, name, start_date, end_date,
                     capacity, length_type, org_unit_id)
                VALUES (?, ?, ?, ?, ?, 30, 'LONG', ?)
                """,
                idOf("businesses", "TBIZ"), externalKey, "예시 과정 " + externalKey,
                Date.valueOf(LocalDate.now().minusMonths(1)),
                Date.valueOf(LocalDate.now().plusMonths(1)),
                idOf("org_units", orgCode));
        return jdbc.queryForObject(
                "SELECT id FROM courses WHERE external_key = ?", Long.class, externalKey);
    }

    /** dueDate가 null이면 상시 업무로 넣는다. */
    private Long insertTask(Long courseId, String title, LocalDate dueDate, boolean needsReview) {
        Date due = dueDate == null ? null : Date.valueOf(dueDate);
        jdbc.update("""
                INSERT INTO tasks
                    (business_id, course_id, area_id, title, needs_review, cycle_no,
                     base_date, offset_days, raw_date, due_date, shift_reasons, status, base_type)
                VALUES (?, ?, ?, ?, ?, 0, ?, 0, ?, ?, '{}', 'TODO', ?)
                """,
                idOf("businesses", "TBIZ"), courseId, idOf("areas", "TAREA1"), title,
                needsReview, due, due, due, dueDate == null ? "ALWAYS" : "START");
        return jdbc.queryForObject(
                "SELECT id FROM tasks WHERE course_id = ? AND title = ?",
                Long.class, courseId, title);
    }

    private void assignTask(Long taskId, String email) {
        jdbc.update("INSERT INTO task_assignees (task_id, user_id) VALUES (?, ?)",
                taskId, userId(email));
    }

    private int versionOf(Long taskId) {
        return jdbc.queryForObject("SELECT version FROM tasks WHERE id = ?", Integer.class, taskId);
    }

    private String statusOf(Long taskId) {
        return jdbc.queryForObject("SELECT status FROM tasks WHERE id = ?", String.class, taskId);
    }

    private long logCount(Long taskId, String action) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM completion_logs WHERE task_id = ? AND action = ?",
                Long.class, taskId, action);
    }

    private org.springframework.test.web.servlet.ResultActions act(
            MockHttpSession session, Long taskId, String action, String body) throws Exception {
        return mockMvc.perform(post("/api/tasks/" + taskId + "/" + action)
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(csrf()));
    }

    /** 담당자가 완료해 둔 할 일을 만든다. */
    private Long completedTask(String externalKey) throws Exception {
        Long courseId = insertCourse(externalKey, "TORG1");
        Long taskId = insertTask(courseId, "내 일", LocalDate.now().plusDays(3), false);
        assignTask(taskId, "t-active@example.com");
        act(assignee(), taskId, "complete", """
                {"memo":"처리했습니다","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isOk());
        reload();
        return taskId;
    }

    // =====================================================
    // TSK04 완료
    // =====================================================

    @Test
    @DisplayName("담당자는 완료하고 기록이 한 건 쌓인다")
    void 담당자는_완료한다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "내 일", LocalDate.now().plusDays(3), false);
        assignTask(taskId, "t-active@example.com");

        act(assignee(), taskId, "complete", """
                {"memo":"처리했습니다","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.completedAt").exists())
                .andExpect(jsonPath("$.permissions.canComplete").value(false));

        assertThat(logCount(taskId, "COMPLETE")).isEqualTo(1);
    }

    @Test
    @DisplayName("담당자가 아니면 완료할 수 없다")
    void 남의_할_일은_완료할_수_없다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "남의 일", LocalDate.now().plusDays(3), false);

        act(assignee(), taskId, "complete", """
                {"memo":"","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("리더도 담당자가 아니면 완료할 수 없다")
    void 리더도_담당이_아니면_완료할_수_없다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "내 일", LocalDate.now().plusDays(3), false);
        assignTask(taskId, "t-active@example.com");

        act(leader1(), taskId, "complete", """
                {"memo":"","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("열람 전용은 배정돼 있어도 완료할 수 없다")
    void 열람_전용은_완료할_수_없다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "내 일", LocalDate.now().plusDays(3), false);
        assignTask(taskId, "t-active@example.com");
        // 담당자 역할을 열람 전용으로 바꾼다. 픽스처를 건드리지 않으려고 여기서만 바꾼다
        jdbc.update("UPDATE user_roles SET role = 'VIEWER' WHERE user_id = ?",
                userId("t-active@example.com"));
        reload();

        act(assignee(), taskId, "complete", """
                {"memo":"","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("조직 범위 열람 전용은 배정돼 있어도 완료 버튼을 받지 못한다")
    void 열람_전용에게는_완료_버튼을_주지_않는다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "내 일", LocalDate.now().plusDays(3), false);
        assignTask(taskId, "t-lead1@example.com");
        // 조직 1 리더를 같은 조직의 열람 전용으로 낮춘다. 조직 범위는 그대로 둔다
        jdbc.update("UPDATE user_roles SET role = 'VIEWER' WHERE user_id = ?",
                userId("t-lead1@example.com"));
        reload();
        MockHttpSession session = leader1();

        // 조회는 되지만 버튼은 꺼져 있어야 한다. permissions와 처리 API가 어긋나면
        // 눌렀을 때 403이 난다
        mockMvc.perform(get("/api/tasks/" + taskId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.task.permissions.canComplete").value(false));

        act(session, taskId, "complete", """
                {"memo":"","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("마감 없는 상시 업무는 완료할 수 없다")
    void 상시_업무는_완료할_수_없다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "상시 업무", null, false);
        assignTask(taskId, "t-active@example.com");

        act(assignee(), taskId, "complete", """
                {"memo":"","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_TASK_STATE"));
    }

    @Test
    @DisplayName("이미 완료된 할 일은 409다")
    void 이미_완료면_거부한다() throws Exception {
        Long taskId = completedTask("C-0001");

        act(assignee(), taskId, "complete", """
                {"memo":"","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ALREADY_COMPLETED"));
    }

    @Test
    @DisplayName("version이 다르면 409다")
    void 버전이_다르면_거부한다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "내 일", LocalDate.now().plusDays(3), false);
        assignTask(taskId, "t-active@example.com");

        act(assignee(), taskId, "complete", """
                {"memo":"","version":%d}""".formatted(versionOf(taskId) + 1))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("VERSION_CONFLICT"));
    }

    @Test
    @DisplayName("처음 읽은 version으로 다시 완료하면 ALREADY_COMPLETED다")
    void 처음_version으로_다시_완료하면_409다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "내 일", LocalDate.now().plusDays(3), false);
        assignTask(taskId, "t-active@example.com");
        int firstVersion = versionOf(taskId);

        act(assignee(), taskId, "complete", """
                {"memo":"처리했습니다","version":%d}""".formatted(firstVersion))
                .andExpect(status().isOk());
        reload();

        // 둘이 같은 화면을 보다가 한 명이 먼저 완료한 경우다. 늦은 쪽은 낡은 version을
        // 들고 있는데, 받아야 할 코드는 VERSION_CONFLICT가 아니라 ALREADY_COMPLETED다
        act(assignee(), taskId, "complete", """
                {"memo":"","version":%d}""".formatted(firstVersion))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ALREADY_COMPLETED"));

        assertThat(logCount(taskId, "COMPLETE")).isEqualTo(1);
    }

    @Test
    @DisplayName("이미 완료된 할 일에 조건부 갱신을 걸면 0건이다")
    void 조건부_갱신은_두_번째가_0건이다() {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "내 일", LocalDate.now().plusDays(3), false);
        Long actor = userId("t-active@example.com");
        OffsetDateTime now = OffsetDateTime.now();

        // 동시 요청에서 진 쪽이 받는 것이 결국 "이미 DONE이라 WHERE에 안 걸려 0건"이다.
        // 순서대로 불러도 같은 분기를 탄다
        assertThat(taskRepository.completeIfOpen(taskId, actor, now, TaskStatus.DONE))
                .isEqualTo(1);
        assertThat(taskRepository.completeIfOpen(taskId, actor, now, TaskStatus.DONE))
                .isEqualTo(0);
        assertThat(statusOf(taskId)).isEqualTo("DONE");
    }

    // =====================================================
    // TSK05 완료 취소
    // =====================================================

    @Test
    @DisplayName("담당자는 본인이 처리한 완료도 취소할 수 없다")
    void 담당자는_본인_완료를_취소할_수_없다() throws Exception {
        Long taskId = completedTask("C-0001");

        act(assignee(), taskId, "cancel", """
                {"memo":"잘못 눌렀습니다","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isForbidden());

        assertThat(logCount(taskId, "CANCEL")).isZero();
    }

    @Test
    @DisplayName("리더는 담당자의 완료를 사유를 적고 취소한다. 완료 기록은 남는다")
    void 리더는_담당자_완료를_취소한다() throws Exception {
        Long taskId = completedTask("C-0001");

        act(leader1(), taskId, "cancel", """
                {"memo":"다시 확인이 필요합니다","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("TODO"))
                .andExpect(jsonPath("$.completedAt").doesNotExist());

        assertThat(statusOf(taskId)).isEqualTo("TODO");
        assertThat(logCount(taskId, "COMPLETE")).isEqualTo(1);
        assertThat(logCount(taskId, "CANCEL")).isEqualTo(1);
    }

    @Test
    @DisplayName("다른 조직 리더는 취소할 수 없다")
    void 다른_조직_리더는_취소할_수_없다() throws Exception {
        Long taskId = completedTask("C-0001");

        act(leader2(), taskId, "cancel", """
                {"memo":"남의 조직입니다","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("리더도 본인이 처리한 완료는 취소할 수 없다")
    void 리더는_본인_완료를_취소할_수_없다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "리더가 처리한 일", LocalDate.now().plusDays(3), false);
        assignTask(taskId, "t-lead1@example.com");
        act(leader1(), taskId, "complete", """
                {"memo":"","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isOk());
        reload();

        act(leader1(), taskId, "cancel", """
                {"memo":"본인이 풀어 보겠습니다","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isForbidden());

        assertThat(logCount(taskId, "CANCEL")).isZero();
    }

    @Test
    @DisplayName("관리자가 처리한 완료는 리더가 취소할 수 없고 관리자가 취소한다")
    void 관리자_완료는_관리자만_취소한다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "관리자가 처리한 일", LocalDate.now().plusDays(3), false);
        assignTask(taskId, "t-admin@example.com");
        act(admin(), taskId, "complete", """
                {"memo":"","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isOk());
        reload();

        act(leader1(), taskId, "cancel", """
                {"memo":"풀어 보겠습니다","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isForbidden());
        assertThat(logCount(taskId, "CANCEL")).isZero();

        act(admin(), taskId, "cancel", """
                {"memo":"관리자가 풉니다","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("TODO"));
        assertThat(logCount(taskId, "CANCEL")).isEqualTo(1);
    }

    @Test
    @DisplayName("같은 등급끼리는 취소할 수 없다")
    void 같은_등급은_취소할_수_없다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "리더가 처리한 일", LocalDate.now().plusDays(3), false);
        assignTask(taskId, "t-lead1@example.com");
        act(leader1(), taskId, "complete", """
                {"memo":"","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isOk());
        reload();

        // 영역 리더도 등급은 같은 2라 풀지 못한다
        act(login("t-arealead@example.com", "테스트영역리더"), taskId, "cancel", """
                {"memo":"풀어 보겠습니다","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isForbidden());

        // 관리자는 등급이 높아 풀 수 있다
        act(admin(), taskId, "cancel", """
                {"memo":"관리자가 풉니다","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("미완료 할 일은 취소할 수 없다")
    void 미완료는_취소할_수_없다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "내 일", LocalDate.now().plusDays(3), false);
        assignTask(taskId, "t-active@example.com");

        act(assignee(), taskId, "cancel", """
                {"memo":"풀겠습니다","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_TASK_STATE"));
    }

    @Test
    @DisplayName("취소 사유가 비면 422다")
    void 사유가_없으면_거부한다() throws Exception {
        Long taskId = completedTask("C-0001");

        act(assignee(), taskId, "cancel", """
                {"memo":"   ","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    @DisplayName("완료를 취소하면 리더 확인도 함께 풀린다")
    void 취소하면_확인도_풀린다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "확인 필요한 일", LocalDate.now().plusDays(3), true);
        assignTask(taskId, "t-active@example.com");
        act(assignee(), taskId, "complete", """
                {"memo":"","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isOk());
        reload();
        act(leader1(), taskId, "review", """
                {"version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewedAt").exists());
        reload();

        act(leader1(), taskId, "cancel", """
                {"memo":"다시 하겠습니다","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewedAt").doesNotExist())
                .andExpect(jsonPath("$.status").value("TODO"));
    }

    // =====================================================
    // TSK06 리더 확인
    // =====================================================

    @Test
    @DisplayName("그 조직 리더는 완료된 할 일을 확인한다")
    void 리더는_확인한다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "확인 필요한 일", LocalDate.now().plusDays(3), true);
        assignTask(taskId, "t-active@example.com");
        act(assignee(), taskId, "complete", """
                {"memo":"","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isOk());
        reload();

        act(leader1(), taskId, "review", """
                {"version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewedAt").exists())
                .andExpect(jsonPath("$.permissions.canReview").value(false));

        assertThat(logCount(taskId, "REVIEW")).isEqualTo(1);
    }

    @Test
    @DisplayName("확인이 필요 없는 할 일은 확인할 수 없다")
    void 확인_대상이_아니면_거부한다() throws Exception {
        Long taskId = completedTask("C-0001");

        act(leader1(), taskId, "review", """
                {"version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_TASK_STATE"));
    }

    @Test
    @DisplayName("완료되지 않은 할 일은 확인할 수 없다")
    void 미완료는_확인할_수_없다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "확인 필요한 일", LocalDate.now().plusDays(3), true);

        act(leader1(), taskId, "review", """
                {"version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_TASK_STATE"));
    }

    @Test
    @DisplayName("이미 확인했으면 409다")
    void 이미_확인했으면_거부한다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "확인 필요한 일", LocalDate.now().plusDays(3), true);
        assignTask(taskId, "t-active@example.com");
        act(assignee(), taskId, "complete", """
                {"memo":"","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isOk());
        reload();
        act(leader1(), taskId, "review", """
                {"version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isOk());
        reload();

        act(leader1(), taskId, "review", """
                {"version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ALREADY_REVIEWED"));
    }

    @Test
    @DisplayName("처음 읽은 version으로 다시 확인하면 ALREADY_REVIEWED다")
    void 처음_version으로_다시_확인하면_409다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "확인 필요한 일", LocalDate.now().plusDays(3), true);
        assignTask(taskId, "t-active@example.com");
        act(assignee(), taskId, "complete", """
                {"memo":"","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isOk());
        reload();
        int beforeReview = versionOf(taskId);

        act(leader1(), taskId, "review", """
                {"version":%d}""".formatted(beforeReview))
                .andExpect(status().isOk());
        reload();

        act(leader1(), taskId, "review", """
                {"version":%d}""".formatted(beforeReview))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ALREADY_REVIEWED"));

        assertThat(logCount(taskId, "REVIEW")).isEqualTo(1);
    }

    @Test
    @DisplayName("이미 확인된 할 일에 조건부 갱신을 걸면 0건이다")
    void 확인_조건부_갱신은_두_번째가_0건이다() {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "확인 필요한 일", LocalDate.now().plusDays(3), true);
        Long actor = userId("t-lead1@example.com");
        OffsetDateTime now = OffsetDateTime.now();
        taskRepository.completeIfOpen(taskId, userId("t-active@example.com"), now,
                TaskStatus.DONE);

        assertThat(taskRepository.reviewIfNotReviewed(taskId, actor, now, TaskStatus.DONE))
                .isEqualTo(1);
        assertThat(taskRepository.reviewIfNotReviewed(taskId, actor, now, TaskStatus.DONE))
                .isEqualTo(0);
    }

    @Test
    @DisplayName("담당자는 확인할 수 없다")
    void 담당자는_확인할_수_없다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "확인 필요한 일", LocalDate.now().plusDays(3), true);
        assignTask(taskId, "t-active@example.com");
        act(assignee(), taskId, "complete", """
                {"memo":"","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isOk());
        reload();

        act(assignee(), taskId, "review", """
                {"version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("같은 조직의 열람 전용은 확인할 수 없다")
    void 열람_전용은_확인할_수_없다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "확인 필요한 일", LocalDate.now().plusDays(3), true);
        assignTask(taskId, "t-active@example.com");
        act(assignee(), taskId, "complete", """
                {"memo":"","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isOk());
        // 조직 1 리더를 같은 조직의 열람 전용으로 낮춘다. 조직은 그대로라 조회는 된다
        jdbc.update("UPDATE user_roles SET role = 'VIEWER' WHERE user_id = ?",
                userId("t-lead1@example.com"));
        reload();

        act(leader1(), taskId, "review", """
                {"version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("다른 조직 리더는 확인할 수 없다")
    void 다른_조직_리더는_확인할_수_없다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        Long taskId = insertTask(courseId, "확인 필요한 일", LocalDate.now().plusDays(3), true);
        assignTask(taskId, "t-active@example.com");
        act(assignee(), taskId, "complete", """
                {"memo":"","version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isOk());
        reload();

        act(leader2(), taskId, "review", """
                {"version":%d}""".formatted(versionOf(taskId)))
                .andExpect(status().isForbidden());
    }
}