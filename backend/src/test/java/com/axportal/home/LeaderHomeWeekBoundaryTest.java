package com.axportal.home;

import com.axportal.common.config.TimeConfig;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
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
 * HOM02 주별 추이가 주 경계를 KST로 가르는지 본다.
 *
 * 시계를 KST 2026-11-16(월) 00:30으로 고정한다. 이 순간 UTC로는 아직 11-15(일)이라,
 * 서버 시간대를 따르는 구현은 오늘을 하루 전으로 보고 주도 한 주 앞에서 끊는다.
 *
 * 지난 주(11-09~11-15)의 끝 시점은 KST 11-16 00:00이다. 완료 시각이 그 직전이면 지난 주에
 * 끝난 것이고 직후면 끝나지 않은 것이다. 진행 중인 이번 주(11-16~11-22)는 지금(00:30)
 * 기준이다.
 *
 *   X  마감 11-15(일), 끝내지 않음
 *   Y  마감 11-14(토), 끝내지 않음
 *   Z  마감 11-10, 11-15 12:00(KST)에 완료
 *   W  마감 11-10, 11-16 00:10(KST)에 완료. 지난 주 끝 시점에는 아직 끝나지 않았다
 *
 *   지난 주  Y(마감이 11-15보다 앞섬)와 W  = 2건. X는 마감일이 그날이라 아직 지연이 아니다
 *   이번 주  X와 Y  = 2건. W는 00:10에 끝났으므로 지금은 끝난 일이다
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class LeaderHomeWeekBoundaryTest {

    /** KST 2026-11-16 00:30. UTC로는 2026-11-15 15:30이다. */
    private static final Instant NOW = Instant.parse("2026-11-15T15:30:00Z");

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

    private MockHttpSession admin() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"t-admin@example.com","name":"테스트관리자"}""")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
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

    private Long insertCourse() {
        jdbc.update("""
                INSERT INTO courses
                    (business_id, external_key, name, start_date, end_date,
                     capacity, length_type, org_unit_id)
                VALUES (?, 'C-0001', '예시 과정', ?, ?, 30, 'LONG', ?)
                """,
                businessId(), Date.valueOf(LocalDate.of(2026, 9, 1)),
                Date.valueOf(LocalDate.of(2027, 2, 28)), idOf("org_units", "TORG1"));
        return jdbc.queryForObject(
                "SELECT id FROM courses WHERE external_key = 'C-0001'", Long.class);
    }

    /** 2026-09-01 KST에 만들어진 미완료 할 일. */
    private Long insertTask(Long courseId, String title, LocalDate due) {
        jdbc.update("""
                INSERT INTO tasks
                    (business_id, course_id, area_id, title, needs_review, cycle_no,
                     base_date, offset_days, raw_date, due_date, shift_reasons, status,
                     base_type, created_at)
                VALUES (?, ?, ?, ?, false, 0, ?, 0, ?, ?, '{}', 'TODO', 'START', ?)
                """,
                businessId(), courseId, idOf("areas", "TAREA1"), title,
                Date.valueOf(due), Date.valueOf(due), Date.valueOf(due),
                Timestamp.from(OffsetDateTime.of(2026, 9, 1, 0, 0, 0, 0,
                        ZoneOffset.ofHours(9)).toInstant()));
        return jdbc.queryForObject(
                "SELECT id FROM tasks WHERE course_id = ? AND title = ?",
                Long.class, courseId, title);
    }

    /** completedAt에 완료한 것으로 하고 완료 기록도 같은 시각으로 남긴다. */
    private void complete(Long taskId, Long courseId, OffsetDateTime completedAt) {
        Timestamp at = Timestamp.from(completedAt.toInstant());
        jdbc.update("""
                UPDATE tasks SET status = 'DONE', completed_by = ?, completed_at = ?
                 WHERE id = ?
                """, userId("t-active@example.com"), at, taskId);
        jdbc.update("""
                INSERT INTO completion_logs
                    (task_id, course_id, action, acted_as, actor_id, memo, created_at)
                VALUES (?, ?, 'COMPLETE', 'SELF', ?, NULL, ?)
                """, taskId, courseId, userId("t-active@example.com"), at);
    }

    @Test
    @DisplayName("KST 월요일 00:30에도 주를 KST로 가르고 지난 주 끝 시점의 완료 여부를 되짚는다")
    void 주_경계는_KST로_가른다() throws Exception {
        Long course = insertCourse();
        insertTask(course, "X 일요일 마감", LocalDate.of(2026, 11, 15));
        insertTask(course, "Y 토요일 마감", LocalDate.of(2026, 11, 14));
        Long z = insertTask(course, "Z 일요일에 완료", LocalDate.of(2026, 11, 10));
        complete(z, course, OffsetDateTime.of(2026, 11, 15, 12, 0, 0, 0, ZoneOffset.ofHours(9)));
        Long w = insertTask(course, "W 월요일 새벽에 완료", LocalDate.of(2026, 11, 10));
        complete(w, course, OffsetDateTime.of(2026, 11, 16, 0, 10, 0, 0, ZoneOffset.ofHours(9)));

        mockMvc.perform(get("/api/home/leader")
                        .session(admin())
                        .param("businessId", String.valueOf(businessId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counts.total").value(4))
                .andExpect(jsonPath("$.counts.done").value(2))
                .andExpect(jsonPath("$.counts.overdue").value(2))
                .andExpect(jsonPath("$.weeklyOverdue.length()").value(8))
                // UTC 날짜로 오늘을 보면 마지막 주가 11-09가 된다
                .andExpect(jsonPath("$.weeklyOverdue[7].weekStart").value("2026-11-16"))
                .andExpect(jsonPath("$.weeklyOverdue[7].weekEnd").value("2026-11-22"))
                .andExpect(jsonPath("$.weeklyOverdue[7].overdue").value(2))
                .andExpect(jsonPath("$.weeklyOverdue[6].weekStart").value("2026-11-09"))
                .andExpect(jsonPath("$.weeklyOverdue[6].weekEnd").value("2026-11-15"))
                .andExpect(jsonPath("$.weeklyOverdue[6].overdue").value(2))
                .andExpect(jsonPath("$.weeklyOverdue[5].weekStart").value("2026-11-02"))
                .andExpect(jsonPath("$.weeklyOverdue[5].overdue").value(0));
    }
}