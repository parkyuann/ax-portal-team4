package com.axportal.common;

import com.axportal.common.config.TimeConfig;
import java.sql.Date;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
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
 * 날짜로 판정하는 곳이 KST 날짜를 쓰는지 본다(이슈 #95).
 *
 * 시계를 KST 2026-11-17 00:30으로 고정한다. 이 순간 UTC 날짜는 11-16이라, 서버 기본
 * 시간대를 쓰는 구현은 하루 전 날짜로 판정한다. 고정한 날짜가 실제 오늘과 다르므로
 * 시계를 쓰지 않고 LocalDate.now()를 부르는 구현은 아래 단언 중 일부가 실패한다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class KstBoundaryTest {

    /** KST 2026-11-17 00:30. UTC로는 2026-11-16 15:30이다. */
    private static final Instant NOW = Instant.parse("2026-11-16T15:30:00Z");
    private static final LocalDate KST_TODAY = LocalDate.of(2026, 11, 17);

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW, TimeConfig.KST);
        }
    }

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

    private Long idOf(String table, String code) {
        return jdbc.queryForObject("SELECT id FROM " + table + " WHERE code = ?", Long.class, code);
    }

    private Long businessId() {
        return idOf("businesses", "TBIZ");
    }

    private Long insertCourse(String externalKey, LocalDate start, LocalDate end) {
        jdbc.update("""
                INSERT INTO courses
                    (business_id, external_key, name, start_date, end_date,
                     capacity, length_type, org_unit_id)
                VALUES (?, ?, ?, ?, ?, 30, 'LONG', ?)
                """,
                businessId(), externalKey, "예시 과정 " + externalKey,
                Date.valueOf(start), Date.valueOf(end), idOf("org_units", "TORG1"));
        return jdbc.queryForObject(
                "SELECT id FROM courses WHERE external_key = ?", Long.class, externalKey);
    }

    private void insertAssignedTask(Long courseId, String title, LocalDate due) {
        jdbc.update("""
                INSERT INTO tasks
                    (business_id, course_id, area_id, title, needs_review, cycle_no,
                     base_date, offset_days, raw_date, due_date, shift_reasons, status, base_type)
                VALUES (?, ?, ?, ?, false, 0, ?, 0, ?, ?, '{}', 'TODO', 'START')
                """,
                businessId(), courseId, idOf("areas", "TAREA1"), title,
                Date.valueOf(due), Date.valueOf(due), Date.valueOf(due));
        Long taskId = jdbc.queryForObject(
                "SELECT id FROM tasks WHERE course_id = ? AND title = ?",
                Long.class, courseId, title);
        jdbc.update("""
                INSERT INTO task_assignees (task_id, user_id)
                SELECT ?, id FROM users WHERE email = 't-active@example.com'
                """, taskId);
        // 앱은 과정 담당자에서 할 일 담당자를 만든다. 같은 상태로 맞춘다(TSK01은 둘 다 본다)
        jdbc.update("""
                INSERT INTO course_assignees (course_id, area_id, user_id)
                SELECT t.course_id, t.area_id, u.id FROM tasks t, users u
                 WHERE t.id = ? AND u.email = 't-active@example.com'
                ON CONFLICT DO NOTHING
                """, taskId);
    }

    @Test
    @DisplayName("KST 00:30에도 KST 날짜로 마감 상태를 가른다")
    void 마감_상태는_KST_날짜로_가른다() throws Exception {
        Long course = insertCourse("C-0001",
                KST_TODAY.minusMonths(1), KST_TODAY.plusMonths(1));
        insertAssignedTask(course, "어제 마감", KST_TODAY.minusDays(1));
        insertAssignedTask(course, "오늘 마감", KST_TODAY);

        MockHttpSession session = login("t-active@example.com", "테스트활성1");
        String overdueTitle = "$.items[?(@.title=='어제 마감')].deadlineState";
        String todayTitle = "$.items[?(@.title=='오늘 마감')].deadlineState";

        mockMvc.perform(get("/api/tasks/my")
                        .session(session)
                        .param("businessId", String.valueOf(businessId())))
                .andExpect(status().isOk())
                // UTC 날짜(11-16)로 판정하면 어제 마감이 DUE_SOON이 된다
                .andExpect(jsonPath(overdueTitle).value("OVERDUE"))
                // 실제 날짜(고정 시계보다 뒤)로 판정하면 오늘 마감이 OVERDUE가 된다
                .andExpect(jsonPath(todayTitle).value("DUE_SOON"));
    }

    @Test
    @DisplayName("KST 00:30에 오늘 시작하고 오늘 끝나는 과정은 진행 중이다")
    void 과정_상태는_KST_날짜로_가른다() throws Exception {
        insertCourse("C-0002", KST_TODAY, KST_TODAY);
        // 하루 뒤에 시작하는 과정은 UTC 날짜(11-16)로 보면 오늘 시작이 아니다
        insertCourse("C-0003", KST_TODAY.plusDays(1), KST_TODAY.plusDays(10));

        MockHttpSession session = login("t-admin@example.com", "테스트관리자");

        mockMvc.perform(get("/api/courses")
                        .session(session)
                        .param("businessId", String.valueOf(businessId()))
                        .param("status", "ONGOING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].externalKey").value("C-0002"));
        mockMvc.perform(get("/api/courses")
                        .session(session)
                        .param("businessId", String.valueOf(businessId()))
                        .param("status", "UPCOMING"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].externalKey").value("C-0003"));
    }
}