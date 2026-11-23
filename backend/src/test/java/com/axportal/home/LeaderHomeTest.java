package com.axportal.home;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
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

import static org.hamcrest.Matchers.closeTo;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HOM02 리더 홈.
 *
 * 날짜는 오늘(KST) 기준 상대값이다. 임박 경계는 영업일이라 주마다 달라지므로 내일
 * 마감처럼 어느 주에 돌려도 경계 안에 드는 값만 단언한다. 주별 추이는 기대값을 같은
 * 규칙으로 계산해서 견준다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class LeaderHomeTest {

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

    private LocalDate today() {
        return LocalDate.now(KST);
    }

    private Timestamp daysAgo(int days) {
        return Timestamp.from(Instant.now().minusSeconds(days * 86400L));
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

    /** dueDate가 null이면 상시 업무로 넣는다. createdDaysAgo일 전에 만들어진 것으로 한다. */
    private Long insertTask(Long courseId, String title, LocalDate dueDate, String areaCode,
                            boolean needsReview, int createdDaysAgo) {
        Date due = dueDate == null ? null : Date.valueOf(dueDate);
        jdbc.update("""
                INSERT INTO tasks
                    (business_id, course_id, area_id, title, needs_review, cycle_no,
                     base_date, offset_days, raw_date, due_date, shift_reasons, status,
                     base_type, created_at)
                VALUES (?, ?, ?, ?, ?, 0, ?, 0, ?, ?, '{}', 'TODO', ?, ?)
                """,
                businessId(), courseId, idOf("areas", areaCode), title, needsReview,
                due, due, due, dueDate == null ? "ALWAYS" : "START", daysAgo(createdDaysAgo));
        return jdbc.queryForObject(
                "SELECT id FROM tasks WHERE course_id = ? AND title = ?",
                Long.class, courseId, title);
    }

    private Long insertTask(Long courseId, String title, LocalDate dueDate) {
        return insertTask(courseId, title, dueDate, "TAREA1", false, 90);
    }

    /** daysAgo일 전 정오(KST)에 완료한 것으로 하고 완료 기록도 남긴다. */
    private Timestamp complete(Long taskId, Long courseId, int daysAgo) {
        Timestamp at = Timestamp.from(today().minusDays(daysAgo).atTime(12, 0)
                .atZone(KST).toInstant());
        jdbc.update("""
                UPDATE tasks SET status = 'DONE', completed_by = ?, completed_at = ?
                 WHERE id = ?
                """, userId("t-active@example.com"), at, taskId);
        jdbc.update("""
                INSERT INTO completion_logs
                    (task_id, course_id, action, acted_as, actor_id, memo, created_at)
                VALUES (?, ?, 'COMPLETE', 'SELF', ?, NULL, ?)
                """, taskId, courseId, userId("t-active@example.com"), at);
        return at;
    }

    private void review(Long taskId) {
        jdbc.update("UPDATE tasks SET reviewed_by = ?, reviewed_at = now() WHERE id = ?",
                userId("t-lead1@example.com"), taskId);
    }

    private ResultActions home(MockHttpSession session, String... params) throws Exception {
        var request = get("/api/home/leader")
                .session(session)
                .param("businessId", String.valueOf(businessId()));
        for (int i = 0; i < params.length; i += 2) {
            request = request.param(params[i], params[i + 1]);
        }
        return mockMvc.perform(request);
    }

    @Test
    @DisplayName("건수는 상시 업무를 빼고 세고 확인 대기는 확인이 필요한 완료만 센다")
    void 건수를_센다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        insertTask(course, "지난 일", today().minusDays(2));
        insertTask(course, "내일 일", today().plusDays(1));
        insertTask(course, "상시 일", null);
        Long waiting = insertTask(course, "확인 대기", today().minusDays(5), "TAREA1", true, 90);
        complete(waiting, course, 3);
        Long reviewed = insertTask(course, "확인한 일", today().minusDays(5), "TAREA1", true, 90);
        complete(reviewed, course, 3);
        review(reviewed);
        Long noNeed = insertTask(course, "확인 불필요", today().minusDays(5), "TAREA1", false, 90);
        complete(noNeed, course, 3);

        home(leader1())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.total").value(5))
                .andExpect(jsonPath("$.counts.done").value(3))
                .andExpect(jsonPath("$.counts.overdue").value(1))
                .andExpect(jsonPath("$.counts.dueSoon").value(1))
                .andExpect(jsonPath("$.counts.awaitingReview").value(1));
    }

    @Test
    @DisplayName("과정별 진행은 상시 업무를 빼고 진행률을 계산한다")
    void 과정별_진행이다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        insertTask(course, "지난 일", today().minusDays(2));
        insertTask(course, "내일 일", today().plusDays(1));
        insertTask(course, "상시 일", null);
        Long waiting = insertTask(course, "확인 대기", today().minusDays(5), "TAREA1", true, 90);
        complete(waiting, course, 3);

        home(leader1())
                .andExpect(jsonPath("$.courseProgress.length()").value(1))
                .andExpect(jsonPath("$.courseProgress[0].courseId").value(String.valueOf(course)))
                .andExpect(jsonPath("$.courseProgress[0].courseName").value("예시 과정 C-0001"))
                .andExpect(jsonPath("$.courseProgress[0].total").value(3))
                .andExpect(jsonPath("$.courseProgress[0].done").value(1))
                .andExpect(jsonPath("$.courseProgress[0].awaitingReview").value(1))
                .andExpect(jsonPath("$.courseProgress[0].progressRate", closeTo(1.0 / 3, 0.001)))
                .andExpect(jsonPath("$.hasMore").value(false));
    }

    @Test
    @DisplayName("진행률이 낮은 과정이 먼저 나오고 할 일이 없는 과정은 맨 뒤다")
    void 진행률_낮은_과정이_먼저다() throws Exception {
        Long slow = insertCourse("C-0001", "TORG1");
        Long fast = insertCourse("C-0002", "TORG1");
        Long alwaysOnly = insertCourse("C-0003", "TORG1");
        insertTask(slow, "느린 과정 일", today().plusDays(20));
        complete(insertTask(fast, "빠른 과정 일", today().plusDays(20)), fast, 1);
        insertTask(alwaysOnly, "상시 일", null);

        home(leader1())
                .andExpect(jsonPath("$.courseProgress[0].courseId").value(String.valueOf(slow)))
                .andExpect(jsonPath("$.courseProgress[1].courseId").value(String.valueOf(fast)))
                .andExpect(jsonPath("$.courseProgress[2].courseId").value(String.valueOf(alwaysOnly)))
                .andExpect(jsonPath("$.courseProgress[2].total").value(0))
                .andExpect(jsonPath("$.courseProgress[2].progressRate").value(0.0));
    }

    @Test
    @DisplayName("리더는 자기 조직 과정만 보고 관리자는 전부 보며 조직·영역으로 좁힐 수 있다")
    void 범위가_갈린다() throws Exception {
        Long mine = insertCourse("C-0001", "TORG1");
        Long other = insertCourse("C-0002", "TORG2");
        insertTask(mine, "내 조직 일", today().plusDays(1), "TAREA1", false, 90);
        insertTask(other, "다른 조직 일", today().plusDays(1), "TAREA2", false, 90);

        home(leader1()).andExpect(jsonPath("$.counts.total").value(1));
        home(admin()).andExpect(jsonPath("$.counts.total").value(2));
        home(admin(), "orgUnitId", String.valueOf(idOf("org_units", "TORG2")))
                .andExpect(jsonPath("$.counts.total").value(1))
                .andExpect(jsonPath("$.courseProgress[0].courseId").value(String.valueOf(other)));
        home(admin(), "areaId", String.valueOf(idOf("areas", "TAREA1")))
                .andExpect(jsonPath("$.counts.total").value(1))
                .andExpect(jsonPath("$.courseProgress[0].courseId").value(String.valueOf(mine)));
    }

    @Test
    @DisplayName("보관한 과정은 건수와 진행에서 빠진다")
    void 보관한_과정은_빠진다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        insertTask(course, "지난 일", today().minusDays(2));
        jdbc.update("UPDATE courses SET archived_at = now(), archived_by = ? WHERE id = ?",
                userId("t-admin@example.com"), course);

        home(admin())
                .andExpect(jsonPath("$.counts.total").value(0))
                .andExpect(jsonPath("$.courseProgress.length()").value(0));
    }

    @Test
    @DisplayName("과정 진행률은 100개까지만 주고 넘으면 hasMore가 참이다")
    void 과정이_많으면_잘린다() throws Exception {
        for (int i = 1; i <= 101; i++) {
            Long course = insertCourse(String.format("C-%04d", i), "TORG1");
            insertTask(course, "일", today().plusDays(20));
        }

        home(leader1())
                .andExpect(jsonPath("$.courseProgress.length()").value(100))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andExpect(jsonPath("$.counts.total").value(101));
    }

    @Test
    @DisplayName("주별 추이는 최근 8주를 월요일부터 주고 그 주 끝 시점에 끝나지 않은 지연 건수를 센다")
    void 주별_추이다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        LocalDate dueA = today().minusDays(10);
        LocalDate dueB = today().minusDays(40);
        // A는 끝내지 않은 일, B는 30일 전에 끝낸 일이다
        insertTask(course, "끝내지 않은 일", dueA, "TAREA1", false, 60);
        Long b = insertTask(course, "한 달 전에 끝낸 일", dueB, "TAREA1", false, 60);
        Instant completedB = complete(b, course, 30).toInstant();

        ResultActions result = home(admin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.weeklyOverdue.length()").value(8))
                .andExpect(jsonPath("$.counts.overdue").value(1));
        LocalDate thisMonday = today().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        for (int i = 0; i < 8; i++) {
            LocalDate weekStart = thisMonday.minusWeeks(7L - i);
            result.andExpect(jsonPath("$.weeklyOverdue[" + i + "].weekStart")
                            .value(weekStart.toString()))
                    .andExpect(jsonPath("$.weeklyOverdue[" + i + "].weekEnd")
                            .value(weekStart.plusDays(6).toString()))
                    .andExpect(jsonPath("$.weeklyOverdue[" + i + "].overdue")
                            .value(expectedOverdue(weekStart, dueA, dueB, completedB)));
        }
    }

    /** 서비스와 같은 규칙을 시험 쪽에서 따로 센다. 진행 중인 주는 지금, 지난 주는 그 주 마지막 날 끝이다. */
    private int expectedOverdue(LocalDate weekStart, LocalDate dueA, LocalDate dueB,
                                Instant completedB) {
        LocalDate weekEnd = weekStart.plusDays(6);
        boolean ongoing = !weekEnd.isBefore(today());
        LocalDate snapshotDate = ongoing ? today() : weekEnd;
        Instant at = ongoing ? Instant.now()
                : weekEnd.plusDays(1).atStartOfDay(KST).toInstant();
        int count = 0;
        if (dueA.isBefore(snapshotDate)) {
            count++;
        }
        if (dueB.isBefore(snapshotDate) && completedB.isAfter(at)) {
            count++;
        }
        return count;
    }

    @Test
    @DisplayName("완료 뒤에 취소하면 취소한 주부터 다시 지연으로 센다")
    void 완료_취소는_다시_센다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        Long task = insertTask(course, "취소된 일", today().minusDays(40), "TAREA1", false, 60);
        complete(task, course, 30);
        jdbc.update("UPDATE tasks SET status = 'TODO', completed_by = NULL, completed_at = NULL "
                + "WHERE id = ?", task);
        jdbc.update("""
                INSERT INTO completion_logs
                    (task_id, course_id, action, acted_as, actor_id, memo, created_at)
                VALUES (?, ?, 'CANCEL', 'SELF', ?, NULL, ?)
                """, task, course, userId("t-active@example.com"),
                Timestamp.from(today().minusDays(10).atTime(12, 0).atZone(KST).toInstant()));

        // 진행 중인 주는 취소 뒤라 지연으로 센다. counts와 같아야 한다
        home(admin())
                .andExpect(jsonPath("$.counts.overdue").value(1))
                .andExpect(jsonPath("$.weeklyOverdue[7].overdue").value(1));
    }

    @Test
    @DisplayName("진행 중인 주는 처리 기록 없이 완료된 일도 현재 상태로 세어 counts와 같다")
    void 이번_주는_현재_상태와_같다() throws Exception {
        Long course = insertCourse("C-0001", "TORG1");
        insertTask(course, "끝내지 않은 일", today().minusDays(10), "TAREA1", false, 60);
        Long done = insertTask(course, "기록 없이 끝낸 일", today().minusDays(5), "TAREA1", false, 60);
        // 완료 기록(completion_logs) 없이 상태만 완료로 바꾼다 (수동 SQL, 가져오기 경로 등)
        jdbc.update("""
                UPDATE tasks SET status = 'DONE', completed_by = ?, completed_at = now()
                 WHERE id = ?
                """, userId("t-active@example.com"), done);

        home(admin())
                .andExpect(jsonPath("$.counts.overdue").value(1))
                .andExpect(jsonPath("$.weeklyOverdue[7].overdue").value(1));
    }

    @Test
    @DisplayName("기간을 주면 그 주들만 주고 to가 오늘보다 뒤여도 이번 주까지만 준다")
    void 기간을_준다() throws Exception {
        LocalDate thisMonday = today().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));

        home(admin(), "from", today().minusWeeks(2).toString())
                .andExpect(jsonPath("$.weeklyOverdue.length()").value(3))
                .andExpect(jsonPath("$.weeklyOverdue[2].weekStart").value(thisMonday.toString()));
        home(admin(), "to", today().minusWeeks(3).toString())
                .andExpect(jsonPath("$.weeklyOverdue.length()").value(8))
                .andExpect(jsonPath("$.weeklyOverdue[7].weekStart")
                        .value(thisMonday.minusWeeks(3).toString()));
        home(admin(), "to", today().plusWeeks(5).toString())
                .andExpect(jsonPath("$.weeklyOverdue[7].weekStart").value(thisMonday.toString()));
        home(admin(), "from", today().plusWeeks(2).toString())
                .andExpect(jsonPath("$.weeklyOverdue.length()").value(0));
    }

    @Test
    @DisplayName("기간이 52주를 넘거나 from이 to보다 뒤면 400이다")
    void 잘못된_기간은_400이다() throws Exception {
        home(admin(), "from", today().minusWeeks(60).toString())
                .andExpect(status().isBadRequest());
        home(admin(), "from", today().toString(), "to", today().minusDays(1).toString())
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("담당자는 403이다")
    void 담당자는_403이다() throws Exception {
        home(assignee()).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("businessId나 조직·영역 id가 숫자가 아니면 400이다")
    void 잘못된_id는_400이다() throws Exception {
        mockMvc.perform(get("/api/home/leader")
                        .session(admin())
                        .param("businessId", "abc"))
                .andExpect(status().isBadRequest());
        home(admin(), "orgUnitId", "abc").andExpect(status().isBadRequest());
        home(admin(), "areaId", "abc").andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("할 일이 없으면 모두 0이고 추이는 8주가 0으로 채워진다")
    void 비어_있다() throws Exception {
        home(admin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.total").value(0))
                .andExpect(jsonPath("$.counts.awaitingReview").value(0))
                .andExpect(jsonPath("$.courseProgress.length()").value(0))
                .andExpect(jsonPath("$.hasMore").value(false))
                .andExpect(jsonPath("$.weeklyOverdue.length()").value(8))
                .andExpect(jsonPath("$.weeklyOverdue[0].overdue").value(0));
    }
}