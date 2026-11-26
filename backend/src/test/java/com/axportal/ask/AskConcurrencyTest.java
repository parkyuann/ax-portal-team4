package com.axportal.ask;

import com.axportal.ask.NlpSearchClient.IntentHit;
import com.axportal.ask.NlpSearchClient.SearchResult;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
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
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * ASK02·ASK03의 동시 요청을 본다.
 *
 * 같은 질문에 요청이 동시에 오면 줄을 세워 처리해야 한다. 그래야 "답 없음"을 두 번
 * 빠르게 눌러도 두 번째가 오류가 되지 않고, 서로 충돌하는 요청은 VERSION_CONFLICT가
 * 아니라 ASK_ALREADY_HANDLED로 나간다.
 *
 * 한 트랜잭션 안에서는 잠금 경쟁이 일어나지 않으므로 트랜잭션 없이 돌리고 픽스처를
 * 클래스 단위로 넣고 지운다. IntentIndexFailureTest와 같은 방식이다.
 * 스레드 타이밍에 기대는 테스트라서 잠금이 없을 때 반드시 실패하지는 않는다.
 * 잠금이 있으면 항상 통과해야 한다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql(statements = "TRUNCATE TABLE businesses, users, audit_logs CASCADE",
        executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
@Sql(scripts = "/permission-fixture.sql",
        executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
@Sql(statements = "TRUNCATE TABLE businesses, users, audit_logs CASCADE",
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_CLASS)
class AskConcurrencyTest {

    private static final int THREADS = 4;

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean NlpSearchClient nlpSearchClient;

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

    private Long businessId() {
        return jdbc.queryForObject("SELECT id FROM businesses WHERE code = 'TBIZ'", Long.class);
    }

    private Long insertScreenIntent(String key) {
        jdbc.update("""
                INSERT INTO intents (business_id, intent_key, name, target_type,
                                     target_screen_path, active)
                VALUES (?, ?, ?, 'SCREEN', '/tasks', true)""", businessId(), key, key + " 화면");
        return jdbc.queryForObject(
                "SELECT id FROM intents WHERE business_id = ? AND intent_key = ?",
                Long.class, businessId(), key);
    }

    /** 후보 두 개를 보여 준 질문을 만든다. 테스트마다 키가 겹치지 않게 접두사를 받는다. */
    private record Shown(String logId, Long first, Long second) {
    }

    private Shown showCandidates(MockHttpSession session, String prefix) throws Exception {
        Long first = insertScreenIntent(prefix + "-A");
        Long second = insertScreenIntent(prefix + "-B");
        doReturn(new SearchResult(
                List.of(new IntentHit(first, 0.7), new IntentHit(second, 0.6)),
                List.of(), "model-1", "content-1"))
                .when(nlpSearchClient).search(any());

        MvcResult result = mockMvc.perform(post("/api/ask")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessId":"%d","question":"애매한 질문"}"""
                                .formatted(businessId()))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andReturn();
        String logId = JsonPath.read(
                result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.logId");
        return new Shown(logId, first, second);
    }

    private Callable<MvcResult> noAnswer(MockHttpSession session, String logId) {
        return () -> mockMvc.perform(post("/api/ask/" + logId + "/no-answer")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                        .with(csrf()))
                .andReturn();
    }

    private Callable<MvcResult> select(MockHttpSession session, String logId, Long intentId) {
        return () -> mockMvc.perform(post("/api/ask/" + logId + "/selection")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"intentId":"%d"}""".formatted(intentId))
                        .with(csrf()))
                .andReturn();
    }

    /** 모든 작업이 준비될 때까지 기다렸다가 한꺼번에 시작한다. */
    private List<MvcResult> runConcurrently(List<Callable<MvcResult>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        try {
            CountDownLatch ready = new CountDownLatch(tasks.size());
            CountDownLatch go = new CountDownLatch(1);
            List<Future<MvcResult>> futures = new ArrayList<>();
            for (Callable<MvcResult> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return task.call();
                }));
            }
            ready.await();
            go.countDown();
            List<MvcResult> results = new ArrayList<>();
            for (Future<MvcResult> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private int statusOf(MvcResult result) {
        return result.getResponse().getStatus();
    }

    private String errorCodeOf(MvcResult result) throws Exception {
        return JsonPath.read(
                result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.error.code");
    }

    @Test
    @DisplayName("답 없음을 동시에 여러 번 보내도 모두 200이고 한 번만 기록된다")
    void 답_없음_동시_요청은_모두_성공한다() throws Exception {
        MockHttpSession session = login();
        Shown shown = showCandidates(session, "NA");

        List<Callable<MvcResult>> tasks = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            tasks.add(noAnswer(session, shown.logId()));
        }
        List<MvcResult> results = runConcurrently(tasks);

        assertThat(results).extracting(this::statusOf).containsOnly(200);
        assertThat(jdbc.queryForObject(
                "SELECT no_answer FROM question_logs WHERE id = ?",
                Boolean.class, Long.valueOf(shown.logId()))).isTrue();
    }

    @Test
    @DisplayName("같은 후보를 동시에 여러 번 골라도 모두 200이고 선택은 하나다")
    void 같은_후보_동시_선택은_모두_성공한다() throws Exception {
        MockHttpSession session = login();
        Shown shown = showCandidates(session, "SEL");

        List<Callable<MvcResult>> tasks = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            tasks.add(select(session, shown.logId(), shown.first()));
        }
        List<MvcResult> results = runConcurrently(tasks);

        assertThat(results).extracting(this::statusOf).containsOnly(200);
        assertThat(jdbc.queryForObject(
                "SELECT selected_intent_id FROM question_logs WHERE id = ?",
                Long.class, Long.valueOf(shown.logId()))).isEqualTo(shown.first());
    }

    @Test
    @DisplayName("동시 요청에서도 신고를 기록하고 먼저 저장된 선택을 보존한다")
    void 선택과_신고의_순서를_일관되게_반영한다() throws Exception {
        MockHttpSession session = login();
        Shown shown = showCandidates(session, "MIX");

        List<MvcResult> results = runConcurrently(List.of(
                select(session, shown.logId(), shown.first()),
                noAnswer(session, shown.logId())));

        MvcResult selection = results.getFirst();
        assertThat(statusOf(results.getLast())).isEqualTo(200);
        var saved = jdbc.queryForMap("""
                SELECT selected_intent_id, no_answer, no_answer_kind FROM question_logs WHERE id = ?
                """, Long.valueOf(shown.logId()));
        assertThat(saved.get("no_answer")).isEqualTo(true);
        if (statusOf(selection) == 200) {
            assertThat(saved.get("selected_intent_id")).isEqualTo(shown.first());
            assertThat(saved.get("no_answer_kind")).isEqualTo("ANSWER_NOT_HELPFUL");
        } else {
            assertThat(statusOf(selection)).isEqualTo(409);
            assertThat(errorCodeOf(selection)).isEqualTo("ASK_ALREADY_HANDLED");
            assertThat(saved.get("selected_intent_id")).isNull();
            assertThat(saved.get("no_answer_kind")).isEqualTo("NO_SUITABLE_CANDIDATE");
        }
    }
}
