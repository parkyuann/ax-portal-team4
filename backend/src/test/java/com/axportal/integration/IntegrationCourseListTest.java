package com.axportal.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.Configuration;
import com.jayway.jsonpath.JsonPath;
import com.jayway.jsonpath.Option;
import java.sql.Date;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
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

/**
 * INT02 사업의 과정별 요약 목록(명세 F25).
 *
 * 인증과 호출 기록은 ServiceTokenFilter가 INT01과 같이 처리한다. 여기서는 목록·from·커서·입력 검증과
 * INT01과 같은 요약 값을 확인한다. 마지막 활동 시각은 courses.updated_at을 직접 정해서 순서를 만든다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class IntegrationCourseListTest {

    private static final String LIST_PATH = "/api/integration/courses/summary";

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

    private Long idOf(String table, String code) {
        return jdbc.queryForObject("SELECT id FROM " + table + " WHERE code = ?", Long.class, code);
    }

    private Long businessId() {
        return idOf("businesses", "TBIZ");
    }

    private Long userId(String email) {
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    /** 발급하고 원문 토큰을 돌려준다. */
    private String issue(Long... businessIds) throws Exception {
        String ids = String.join(",", java.util.Arrays.stream(businessIds)
                .map(id -> "\"" + id + "\"").toList());
        String body = mockMvc.perform(post("/api/admin/api-clients")
                        .session(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"현황 화면\",\"scope\":\"READ\",\"businessIds\":[" + ids + "]}")
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    private Long insertCourse(String externalKey) {
        jdbc.update("""
                INSERT INTO courses
                    (business_id, external_key, name, start_date, end_date,
                     capacity, length_type, org_unit_id)
                VALUES (?, ?, ?, ?, ?, 30, 'LONG', ?)
                """,
                businessId(), externalKey, "예시 과정 " + externalKey,
                Date.valueOf(LocalDate.now().minusMonths(1)),
                Date.valueOf(LocalDate.now().plusMonths(1)),
                idOf("org_units", "TORG1"));
        return jdbc.queryForObject(
                "SELECT id FROM courses WHERE external_key = ?", Long.class, externalKey);
    }

    /** 마지막 활동 시각은 과정의 updated_at이 가장 늦으면 그 값이다(할 일·이력이 없는 과정). */
    private void setActivity(String externalKey, String iso) {
        jdbc.update("UPDATE courses SET updated_at = ? WHERE external_key = ?",
                OffsetDateTime.parse(iso), externalKey);
    }

    private Long insertTask(Long courseId, String title, LocalDate raw, LocalDate due,
                            String shiftReasons, boolean needsReview) {
        jdbc.update("""
                INSERT INTO tasks
                    (business_id, course_id, area_id, title, needs_review, cycle_no,
                     base_date, offset_days, raw_date, due_date, shift_reasons, status, base_type)
                VALUES (?, ?, ?, ?, ?, 0, ?, 0, ?, ?, ?::text[], 'TODO', 'START')
                """,
                businessId(), courseId, idOf("areas", "TAREA1"), title, needsReview,
                Date.valueOf(raw), Date.valueOf(raw), Date.valueOf(due), shiftReasons);
        return jdbc.queryForObject(
                "SELECT id FROM tasks WHERE course_id = ? AND title = ?", Long.class, courseId, title);
    }

    private void markDone(Long taskId) {
        jdbc.update("""
                UPDATE tasks SET status = 'DONE', completed_by = ?, completed_at = now()
                 WHERE id = ?
                """, userId("t-active@example.com"), taskId);
    }

    private ResultActions list(String token, String... nameValue) throws Exception {
        var request = get(LIST_PATH);
        for (int i = 0; i < nameValue.length; i += 2) {
            request.param(nameValue[i], nameValue[i + 1]);
        }
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return mockMvc.perform(request);
    }

    private ResultActions summary(String token, String externalKey) throws Exception {
        return mockMvc.perform(get("/api/integration/courses/" + externalKey + "/summary")
                .param("businessId", String.valueOf(businessId()))
                .header("Authorization", "Bearer " + token));
    }

    private String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    private String nextCursor(String body) {
        Configuration lenient = Configuration.defaultConfiguration()
                .addOptions(Option.DEFAULT_PATH_LEAF_TO_NULL);
        return JsonPath.using(lenient).parse(body).read("$.nextCursor", String.class);
    }

    @Test
    @DisplayName("목록은 사업의 과정을 마지막 활동 시각 오름차순으로 준다")
    void 목록은_오름차순이다() throws Exception {
        String token = issue(businessId());
        insertCourse("L-1");
        insertCourse("L-2");
        insertCourse("L-3");
        setActivity("L-1", "2026-01-02T00:00:00+09:00");
        setActivity("L-2", "2026-01-01T00:00:00+09:00");
        setActivity("L-3", "2026-01-03T00:00:00+09:00");

        list(token, "businessId", String.valueOf(businessId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].externalKey").value("L-2"))
                .andExpect(jsonPath("$.items[1].externalKey").value("L-1"))
                .andExpect(jsonPath("$.items[2].externalKey").value("L-3"))
                .andExpect(jsonPath("$.nextCursor").doesNotExist())
                .andExpect(jsonPath("$.asOf").exists());
    }

    @Test
    @DisplayName("from은 그 시각을 포함해 그 이후로 바뀐 과정만 준다")
    void from은_포함_기준이다() throws Exception {
        String token = issue(businessId());
        insertCourse("F-1");
        insertCourse("F-2");
        insertCourse("F-3");
        setActivity("F-1", "2026-01-01T00:00:00+09:00");
        setActivity("F-2", "2026-01-02T00:00:00+09:00");
        setActivity("F-3", "2026-01-03T00:00:00+09:00");

        list(token, "businessId", String.valueOf(businessId()), "from", "2026-01-02T00:00:00+09:00")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].externalKey").value("F-2"))
                .andExpect(jsonPath("$.items[1].externalKey").value("F-3"));
    }

    @Test
    @DisplayName("쿼리 문자열의 +가 공백으로 와도 from의 오프셋을 읽는다")
    void from의_플러스가_공백이어도_읽는다() throws Exception {
        String token = issue(businessId());
        insertCourse("P-1");
        insertCourse("P-2");
        setActivity("P-1", "2026-01-01T00:00:00+09:00");
        setActivity("P-2", "2026-01-02T00:00:00+09:00");

        list(token, "businessId", String.valueOf(businessId()), "from", "2026-01-02T00:00:00 09:00")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].externalKey").value("P-2"));
    }

    @Test
    @DisplayName("커서로 이어 읽으면 같은 시각의 과정도 건너뛰거나 겹치지 않는다")
    void 커서는_같은_시각에도_이어진다() throws Exception {
        String token = issue(businessId());
        insertCourse("C-1");
        insertCourse("C-2");
        insertCourse("C-3");
        setActivity("C-1", "2026-01-01T00:00:00+09:00");
        setActivity("C-2", "2026-01-01T00:00:00+09:00");
        setActivity("C-3", "2026-01-02T00:00:00+09:00");

        List<String> seen = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            String[] params = cursor == null
                    ? new String[] {"businessId", String.valueOf(businessId()), "limit", "1"}
                    : new String[] {"businessId", String.valueOf(businessId()), "limit", "1",
                            "cursor", cursor};
            String body = body(list(token, params).andExpect(status().isOk()));
            seen.add(JsonPath.read(body, "$.items[0].externalKey"));
            cursor = nextCursor(body);
            pages++;
        } while (cursor != null && pages < 10);

        // 같은 시각은 id 순이다. C-1이 먼저 만들어져 id가 작다
        assertThat(seen).containsExactly("C-1", "C-2", "C-3");
    }

    @Test
    @DisplayName("보관한 과정은 목록에서 빠진다")
    void 보관한_과정은_빠진다() throws Exception {
        String token = issue(businessId());
        insertCourse("A-1");
        insertCourse("A-2");
        jdbc.update("UPDATE courses SET archived_at = now(), archived_by = ? WHERE external_key = 'A-1'",
                userId("t-admin@example.com"));

        list(token, "businessId", String.valueOf(businessId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].externalKey").value("A-2"));
    }

    @Test
    @DisplayName("목록의 요약은 INT01과 같은 값이다")
    void 요약은_INT01과_같다() throws Exception {
        String token = issue(businessId());
        Long course = insertCourse("S-1");
        Long done = insertTask(course, "지난 일", LocalDate.now().minusDays(3),
                LocalDate.now().minusDays(2), "{}", false);
        insertTask(course, "다음 일", LocalDate.now().plusDays(1),
                LocalDate.now().plusDays(2), "{}", true);
        markDone(done);

        String listBody = body(list(token, "businessId", String.valueOf(businessId()))
                .andExpect(status().isOk()));
        String oneBody = body(summary(token, "S-1").andExpect(status().isOk()));

        for (String field : new String[] {"externalKey", "total", "done", "overdue", "dueSoon",
                "awaitingReview", "lastActivityAt"}) {
            Object inList = JsonPath.read(listBody, "$.items[0]." + field);
            Object inOne = JsonPath.read(oneBody, "$." + field);
            assertThat(inList).as(field).isEqualTo(inOne);
        }
        assertThat((Integer) JsonPath.read(listBody, "$.items[0].total")).isEqualTo(2);
        assertThat((Integer) JsonPath.read(listBody, "$.items[0].done")).isEqualTo(1);
        assertThat((String) JsonPath.read(listBody, "$.items[0].nextDue.title")).isEqualTo("다음 일");
    }

    @Test
    @DisplayName("할 일이 없는 과정은 건수 0과 nextDue 없음으로 나온다")
    void 할_일이_없으면_0이다() throws Exception {
        String token = issue(businessId());
        insertCourse("E-1");

        list(token, "businessId", String.valueOf(businessId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].externalKey").value("E-1"))
                .andExpect(jsonPath("$.items[0].total").value(0))
                .andExpect(jsonPath("$.items[0].done").value(0))
                .andExpect(jsonPath("$.items[0].overdue").value(0))
                .andExpect(jsonPath("$.items[0].dueSoon").value(0))
                .andExpect(jsonPath("$.items[0].awaitingReview").value(0))
                .andExpect(jsonPath("$.items[0].nextDue").doesNotExist());
    }

    @Test
    @DisplayName("할 일이 바뀌면 과정의 마지막 활동 시각이 따라가 from에 잡힌다")
    void 할_일_변경도_활동으로_본다() throws Exception {
        String token = issue(businessId());
        Long withTask = insertCourse("T-1");
        insertCourse("T-2");
        setActivity("T-1", "2020-01-01T00:00:00+09:00");
        setActivity("T-2", "2020-01-01T00:00:00+09:00");
        insertTask(withTask, "새 일", LocalDate.now(), LocalDate.now().plusDays(1), "{}", false);

        list(token, "businessId", String.valueOf(businessId()),
                "from", OffsetDateTime.now().minusDays(1).toString())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].externalKey").value("T-1"));
    }

    @Test
    @DisplayName("businessId·from·limit·cursor 형식이 틀리면 INVALID_QUERY다")
    void 잘못된_입력은_INVALID_QUERY다() throws Exception {
        String token = issue(businessId());
        String id = String.valueOf(businessId());
        String[][] bad = {
                {"businessId", "abc"},
                {"businessId", id, "from", "어제"},
                {"businessId", id, "limit", "0"},
                {"businessId", id, "limit", "101"},
                {"businessId", id, "limit", "x"},
                {"businessId", id, "cursor", "@@@"},
                {"businessId", id, "cursor", "YWJj"},
        };
        for (String[] params : bad) {
            list(token, params)
                    .andExpect(status().is4xxClientError())
                    .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
        }
    }

    @Test
    @DisplayName("토큰이 없으면 401 UNAUTHENTICATED다")
    void 토큰이_없으면_401이다() throws Exception {
        list(null, "businessId", String.valueOf(businessId()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
    }

    @Test
    @DisplayName("사람 세션으로 부르면 401 WRONG_AUTH_TYPE이다")
    void 사람_세션은_401이다() throws Exception {
        mockMvc.perform(get(LIST_PATH)
                        .param("businessId", String.valueOf(businessId()))
                        .session(admin()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("WRONG_AUTH_TYPE"));
    }

    @Test
    @DisplayName("토큰이 허용하지 않은 사업이면 403이다")
    void 허용하지_않은_사업은_403이다() throws Exception {
        String token = issue(businessId());
        list(token, "businessId", String.valueOf(businessId() + 9999))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("호출하면 쿼리를 뺀 경로와 응답 코드가 호출 기록에 남는다")
    void 호출_기록이_남는다() throws Exception {
        String token = issue(businessId());
        list(token, "businessId", String.valueOf(businessId())).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM api_call_logs
                 WHERE request_path = '/api/integration/courses/summary' AND status_code = 200
                """, Integer.class)).isEqualTo(1);
    }
}
