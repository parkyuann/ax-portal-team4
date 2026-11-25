package com.axportal.task;

import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.time.LocalDate;
import java.util.Map;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * TSK04 완료, TSK05 완료 취소, TSK06 리더 확인의 Idempotency-Key.
 *
 * 같은 키와 본문으로 다시 보내면 처음 응답이 돌아오고 처리 기록이 늘지 않는다.
 * 키가 없으면 지금처럼 동작한다. 픽스처의 사용자는 TaskCommandTest와 같다.
 *   t-active 담당자, t-lead1 같은 조직의 리더
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class TaskIdempotencyTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;

    /** jdbc로 행을 고치거나 읽기 전에 부른다. 1차 캐시의 옛 엔티티를 비워 DB에서 다시 읽게 한다. */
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

    private MockHttpSession assignee() throws Exception {
        return login("t-active@example.com", "테스트활성1");
    }

    private MockHttpSession leader1() throws Exception {
        return login("t-lead1@example.com", "테스트리더1");
    }

    private Long idOf(String table, String code) {
        return jdbc.queryForObject("SELECT id FROM " + table + " WHERE code = ?", Long.class, code);
    }

    private Long userId(String email) {
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    /** 담당자가 배정된 마감 있는 할 일 하나를 만든다. */
    private Long openTask(boolean needsReview) {
        jdbc.update("""
                INSERT INTO courses
                    (business_id, external_key, name, start_date, end_date,
                     capacity, length_type, org_unit_id)
                VALUES (?, 'C-0001', '예시 과정', ?, ?, 30, 'LONG', ?)
                """,
                idOf("businesses", "TBIZ"),
                Date.valueOf(LocalDate.now().minusMonths(1)),
                Date.valueOf(LocalDate.now().plusMonths(1)),
                idOf("org_units", "TORG1"));
        Long course = jdbc.queryForObject(
                "SELECT id FROM courses WHERE external_key = 'C-0001'", Long.class);

        LocalDate due = LocalDate.now().plusDays(7);
        jdbc.update("""
                INSERT INTO tasks
                    (business_id, course_id, area_id, title, needs_review, cycle_no,
                     base_date, offset_days, raw_date, due_date, shift_reasons, status, base_type)
                VALUES (?, ?, ?, '예시 할 일', ?, 0, ?, 0, ?, ?, '{}', 'TODO', 'START')
                """,
                idOf("businesses", "TBIZ"), course, idOf("areas", "TAREA1"), needsReview,
                Date.valueOf(due), Date.valueOf(due), Date.valueOf(due));
        Long task = jdbc.queryForObject(
                "SELECT id FROM tasks WHERE course_id = ?", Long.class, course);
        jdbc.update("INSERT INTO task_assignees (task_id, user_id) VALUES (?, ?)",
                task, userId("t-active@example.com"));
        return task;
    }

    private void markDone(Long taskId) {
        jdbc.update("""
                UPDATE tasks SET status = 'DONE', completed_by = ?, completed_at = now()
                 WHERE id = ?
                """, userId("t-active@example.com"), taskId);
        reload();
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

    private long keyRows() {
        return jdbc.queryForObject("SELECT count(*) FROM idempotency_keys", Long.class);
    }

    private ResultActions send(MockHttpSession session, Long taskId, String action,
                               String key, String body) throws Exception {
        MockHttpServletRequestBuilder request = post("/api/tasks/" + taskId + "/" + action)
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(csrf());
        if (key != null) {
            request = request.header("Idempotency-Key", key);
        }
        return mockMvc.perform(request);
    }

    private String bodyOf(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    /** 저장 열이 jsonb라 공백과 키 순서가 다를 수 있어 문자열이 아니라 내용으로 비교한다. */
    private void assertSameJson(String actual, String expected) {
        assertThat(JsonPath.<Map<String, Object>>read(actual, "$"))
                .isEqualTo(JsonPath.<Map<String, Object>>read(expected, "$"));
    }

    private String completeBody(Long taskId, String memo) {
        return "{\"memo\":\"%s\",\"version\":%d}".formatted(memo, versionOf(taskId));
    }

    @Test
    @DisplayName("완료: 같은 키와 본문으로 다시 보내면 처음 응답이고 기록이 늘지 않는다")
    void 완료는_같은_키로_다시_보내면_처음_응답이다() throws Exception {
        Long task = openTask(false);
        MockHttpSession session = assignee();
        String body = completeBody(task, "끝냈습니다");

        String first = bodyOf(send(session, task, "complete", "key-1", body)
                .andExpect(status().isOk()));
        reload();
        String second = bodyOf(send(session, task, "complete", "key-1", body)
                .andExpect(status().isOk()));

        assertSameJson(second, first);
        reload();
        assertThat(logCount(task, "COMPLETE")).isEqualTo(1);

        // 키를 바꾸면 새 요청이다. 이미 완료라 ALREADY_COMPLETED다
        reload();
        send(session, task, "complete", "key-2", body)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ALREADY_COMPLETED"));
        assertThat(logCount(task, "COMPLETE")).isEqualTo(1);
        // 실패한 key-2는 저장하지 않는다. key-1만 남는다
        assertThat(keyRows()).isEqualTo(1);
    }

    @Test
    @DisplayName("완료 취소: 같은 키와 본문으로 다시 보내면 처음 응답이고 기록이 늘지 않는다")
    void 취소는_같은_키로_다시_보내면_처음_응답이다() throws Exception {
        Long task = openTask(false);
        markDone(task);
        // 담당자는 본인 완료를 취소할 수 없어 리더가 취소한다
        MockHttpSession session = leader1();
        String body = "{\"memo\":\"잘못 눌렀습니다\",\"version\":%d}".formatted(versionOf(task));

        String first = bodyOf(send(session, task, "cancel", "key-1", body)
                .andExpect(status().isOk()));
        reload();
        String second = bodyOf(send(session, task, "cancel", "key-1", body)
                .andExpect(status().isOk()));

        assertSameJson(second, first);
        reload();
        assertThat(logCount(task, "CANCEL")).isEqualTo(1);
        assertThat(statusOf(task)).isEqualTo("TODO");
    }

    @Test
    @DisplayName("리더 확인: 같은 키와 본문으로 다시 보내면 처음 응답이고 기록이 늘지 않는다")
    void 확인은_같은_키로_다시_보내면_처음_응답이다() throws Exception {
        Long task = openTask(true);
        markDone(task);
        MockHttpSession session = leader1();
        String body = "{\"version\":%d}".formatted(versionOf(task));

        String first = bodyOf(send(session, task, "review", "key-1", body)
                .andExpect(status().isOk()));
        reload();
        String second = bodyOf(send(session, task, "review", "key-1", body)
                .andExpect(status().isOk()));

        assertSameJson(second, first);
        reload();
        assertThat(logCount(task, "REVIEW")).isEqualTo(1);
    }

    @Test
    @DisplayName("같은 키로 다른 본문을 보내면 409 IDEMPOTENCY_KEY_REUSED이고 처리하지 않는다")
    void 같은_키_다른_본문은_409다() throws Exception {
        Long task = openTask(false);
        MockHttpSession session = assignee();

        send(session, task, "complete", "key-1", completeBody(task, "끝냈습니다"))
                .andExpect(status().isOk());
        reload();
        send(session, task, "complete", "key-1", completeBody(task, "다른 메모"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("IDEMPOTENCY_KEY_REUSED"));

        reload();
        assertThat(logCount(task, "COMPLETE")).isEqualTo(1);
    }

    @Test
    @DisplayName("실패한 요청은 저장하지 않아 같은 키로 다시 보낼 수 있다")
    void 실패한_요청은_같은_키로_다시_보낼_수_있다() throws Exception {
        Long task = openTask(false);
        MockHttpSession session = assignee();

        // version이 맞지 않아 실패한다
        send(session, task, "complete", "key-1",
                "{\"memo\":\"끝냈습니다\",\"version\":99}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("VERSION_CONFLICT"));
        assertThat(keyRows()).isZero();

        reload();
        send(session, task, "complete", "key-1", completeBody(task, "끝냈습니다"))
                .andExpect(status().isOk());

        reload();
        assertThat(logCount(task, "COMPLETE")).isEqualTo(1);
        assertThat(keyRows()).isEqualTo(1);
    }

    @Test
    @DisplayName("키가 128자를 넘으면 422이고 처리하지 않는다")
    void 키가_길면_422다() throws Exception {
        Long task = openTask(false);

        send(assignee(), task, "complete", "k".repeat(129), completeBody(task, "끝냈습니다"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("Idempotency-Key"));

        reload();
        assertThat(statusOf(task)).isEqualTo("TODO");
    }

    @Test
    @DisplayName("키 없이 보낸 요청은 지금처럼 동작하고 저장하지 않는다")
    void 키가_없으면_지금처럼_동작한다() throws Exception {
        Long task = openTask(false);
        MockHttpSession session = assignee();
        String body = completeBody(task, "끝냈습니다");

        send(session, task, "complete", null, body).andExpect(status().isOk());
        reload();
        send(session, task, "complete", null, body)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ALREADY_COMPLETED"));

        reload();
        assertThat(logCount(task, "COMPLETE")).isEqualTo(1);
        assertThat(keyRows()).isZero();
    }

    @Test
    @DisplayName("저장된 응답과 현재 상태가 달라도 같은 키는 저장된 응답을 돌려주고 상태를 바꾸지 않는다")
    void 상태가_바뀐_뒤에도_처음_응답을_돌려준다() throws Exception {
        Long task = openTask(false);
        MockHttpSession session = assignee();
        String body = completeBody(task, "끝냈습니다");

        String first = bodyOf(send(session, task, "complete", "key-1", body)
                .andExpect(status().isOk()));
        reload();
        // 키 없이 리더가 취소해 상태를 TODO로 되돌린다
        send(leader1(), task, "cancel", null,
                "{\"memo\":\"취소\",\"version\":%d}".formatted(versionOf(task)))
                .andExpect(status().isOk());
        reload();
        assertThat(statusOf(task)).isEqualTo("TODO");

        String replay = bodyOf(send(session, task, "complete", "key-1", body)
                .andExpect(status().isOk()));

        assertSameJson(replay, first);
        reload();
        assertThat(statusOf(task)).isEqualTo("TODO");
        assertThat(logCount(task, "COMPLETE")).isEqualTo(1);
        assertThat(logCount(task, "CANCEL")).isEqualTo(1);
    }
}
