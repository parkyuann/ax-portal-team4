package com.axportal.task;

import com.jayway.jsonpath.JsonPath;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 같은 순간에 들어온 완료 요청 둘.
 *
 * 명세 1.3이 "동시 요청은 DB 조건부 갱신으로 한 건만 상태 전이"를 요구한다. 순서대로
 * 보내는 테스트는 두 번째가 isDone에서 먼저 걸려 조건부 갱신까지 내려가지 않는다.
 * 여기서만 두 UPDATE가 실제로 부딪힌다.
 *
 * @Transactional을 쓰지 않는다. 스레드 둘이 각자 다른 트랜잭션으로 들어와야 하고,
 * 테스트 트랜잭션 안에 있으면 서로의 데이터를 보지 못한다. 그래서 넣은 데이터가
 * 커밋된 채 남고, 클래스가 끝날 때 정리 스크립트로 지운다.
 *
 * 경합이 실제로 일어나지 않아도 실패하지 않는다. 둘이 순서대로 실행되면 늦은 쪽은
 * isDone에서 걸려 같은 409 ALREADY_COMPLETED를 받는다. 단정이 "하나는 200, 하나는
 * 409 ALREADY_COMPLETED"라서 어느 쪽으로 풀리든 통과한다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql(scripts = "/permission-fixture.sql",
        executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
@Sql(scripts = "/concurrency-cleanup.sql",
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_CLASS)
class TaskConcurrencyTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;

    @Test
    @DisplayName("같은 순간에 둘이 완료하면 하나만 성공하고 기록도 한 건이다")
    void 동시_완료는_한_건만_성공한다() throws Exception {
        Long courseId = insertCourse("C-RACE", "TORG1");
        Long taskId = insertTask(courseId, "동시 완료 확인", LocalDate.now().plusDays(3));
        assignTask(taskId, "t-active@example.com");
        int version = versionOf(taskId);

        // 세션을 둘로 나눈다. 한 사람이 두 번 눌렀거나 두 화면에서 눌린 경우다
        MockHttpSession first = login();
        MockHttpSession second = login();

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<MockHttpServletResponse>> results = List.of(
                    pool.submit(completeCall(first, taskId, version, ready, start)),
                    pool.submit(completeCall(second, taskId, version, ready, start)));

            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<MockHttpServletResponse> responses = List.of(
                    results.get(0).get(20, TimeUnit.SECONDS),
                    results.get(1).get(20, TimeUnit.SECONDS));
            assertThat(responses).extracting(MockHttpServletResponse::getStatus)
                    .containsExactlyInAnyOrder(200, 409);

            // 진 쪽이 VERSION_CONFLICT로 나가면 화면이 "이미 완료됨"을 안내하지 못한다.
            // 상태 코드는 둘 다 409라 코드까지 봐야 구분된다
            String loserBody = responses.stream()
                    .filter(r -> r.getStatus() == 409)
                    .findFirst().orElseThrow()
                    .getContentAsString();
            assertThat(JsonPath.<String>read(loserBody, "$.error.code"))
                    .isEqualTo("ALREADY_COMPLETED");
        } finally {
            pool.shutdownNow();
        }

        assertThat(statusOf(taskId)).isEqualTo("DONE");
        // 두 번 성공했다면 여기가 2가 된다
        assertThat(logCount(taskId, "COMPLETE")).isEqualTo(1);
    }

    /** 둘이 모두 준비된 뒤에 함께 출발한다. */
    private Callable<MockHttpServletResponse> completeCall(MockHttpSession session, Long taskId, int version,
                                                           CountDownLatch ready, CountDownLatch start) {
        return () -> {
            ready.countDown();
            start.await(10, TimeUnit.SECONDS);
            MvcResult result = mockMvc.perform(post("/api/tasks/" + taskId + "/complete")
                            .session(session)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"memo":"","version":%d}""".formatted(version))
                            .with(csrf()))
                    .andReturn();
            return result.getResponse();
        };
    }

    private MockHttpSession login() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"t-active@example.com","name":"테스트활성1"}""")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private Long idOf(String table, String code) {
        return jdbc.queryForObject(
                "SELECT id FROM " + table + " WHERE code = ?", Long.class, code);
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

    private Long insertTask(Long courseId, String title, LocalDate dueDate) {
        Date due = Date.valueOf(dueDate);
        jdbc.update("""
                INSERT INTO tasks
                    (business_id, course_id, area_id, title, needs_review, cycle_no,
                     base_date, offset_days, raw_date, due_date, shift_reasons, status, base_type)
                VALUES (?, ?, ?, ?, false, 0, ?, 0, ?, ?, '{}', 'TODO', 'START')
                """,
                idOf("businesses", "TBIZ"), courseId, idOf("areas", "TAREA1"), title,
                due, due, due);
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
}