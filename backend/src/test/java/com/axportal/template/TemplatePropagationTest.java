package com.axportal.template;

import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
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
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * TPL04 템플릿 수정이 이미 만든 할 일에 반영되는지(운영 Q&A 23).
 *
 * 할 일은 등록 API를 거치지 않고 직접 넣는다. 날짜는 고정값이다. 월요일에 시작하고
 * 공휴일이 없는 주를 골랐다. 오늘 기준으로 두면 주말과 휴일에 걸려 마감 기대값이 흔들린다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class TemplatePropagationTest {

    private static final LocalDate START = LocalDate.of(2027, 4, 5);
    private static final LocalDate END = LocalDate.of(2027, 6, 30);
    private static final LocalDate CYCLE_START_DATE = LocalDate.of(2027, 4, 1);
    private static final LocalDate CYCLE_END_DATE = LocalDate.of(2027, 4, 29);

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;

    private record Created(String id, int version) {
    }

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

    private Created createTemplate(MockHttpSession session) throws Exception {
        return createTemplate(session, "START");
    }

    private Created createTemplate(MockHttpSession session, String base) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/admin/templates")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessId":"%d","key":"TPL-P","name":"수강생 등록","stage":"등록",
                                 "areaId":"%d","tags":["세금"],"base":"%s","offset":3,
                                 "performer":"교육팀"}"""
                                .formatted(idOf("businesses", "TBIZ"), idOf("areas", "TAREA1"), base))
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        return new Created(JsonPath.read(body, "$.id"), JsonPath.read(body, "$.version"));
    }

    private void patchTemplate(MockHttpSession session, Created template, String fields)
            throws Exception {
        mockMvc.perform(patch("/api/admin/templates/" + template.id())
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":%d,%s}".formatted(template.version(), fields))
                        .with(csrf()))
                .andExpect(status().isOk());
        // 서비스가 바꾼 값을 JDBC로 읽기 전에 DB로 내보낸다. 테스트는 커밋하지 않는다
        em.flush();
        em.clear();
    }

    private Long insertCourse(String externalKey) {
        return insertCourse(externalKey, "LONG");
    }

    private Long insertCourse(String externalKey, String lengthType) {
        jdbc.update("""
                INSERT INTO courses
                    (business_id, external_key, name, start_date, end_date,
                     capacity, length_type, org_unit_id)
                VALUES (?, ?, ?, ?, ?, 30, ?, ?)
                """,
                idOf("businesses", "TBIZ"), externalKey, "예시 과정 " + externalKey,
                java.sql.Date.valueOf(START), java.sql.Date.valueOf(END), lengthType,
                idOf("org_units", "TORG1"));
        return jdbc.queryForObject(
                "SELECT id FROM courses WHERE external_key = ?", Long.class, externalKey);
    }

    /** 시작일 기준 offset 3인 할 일이다. 마감은 시작일 + 3일(목요일)이다. */
    private Long insertTask(Long courseId, String templateId, String title, boolean done) {
        LocalDate due = START.plusDays(3);
        jdbc.update("""
                INSERT INTO tasks
                    (business_id, course_id, template_id, area_id, title, needs_review, cycle_no,
                     base_date, offset_days, raw_date, due_date, shift_reasons, status, base_type)
                VALUES (?, ?, ?, ?, ?, false, 0, ?, 3, ?, ?, '{}', 'TODO', 'START')
                """,
                idOf("businesses", "TBIZ"), courseId, Long.parseLong(templateId),
                idOf("areas", "TAREA1"), title,
                java.sql.Date.valueOf(START), java.sql.Date.valueOf(due), java.sql.Date.valueOf(due));
        Long taskId = jdbc.queryForObject(
                "SELECT id FROM tasks WHERE course_id = ? AND template_id = ?",
                Long.class, courseId, Long.parseLong(templateId));
        if (done) {
            jdbc.update("""
                    UPDATE tasks SET status = 'DONE', completed_by = ?, completed_at = now()
                     WHERE id = ?
                    """, userId("t-active@example.com"), taskId);
        }
        return taskId;
    }

    private String titleOf(Long taskId) {
        return jdbc.queryForObject("SELECT title FROM tasks WHERE id = ?", String.class, taskId);
    }

    private LocalDate dueOf(Long taskId) {
        return jdbc.queryForObject("SELECT due_date FROM tasks WHERE id = ?", LocalDate.class, taskId);
    }

    private LocalDate rawOf(Long taskId) {
        return jdbc.queryForObject("SELECT raw_date FROM tasks WHERE id = ?", LocalDate.class, taskId);
    }

    private int offsetOf(Long taskId) {
        return jdbc.queryForObject("SELECT offset_days FROM tasks WHERE id = ?", Integer.class, taskId);
    }

    private boolean needsReviewOf(Long taskId) {
        return jdbc.queryForObject("SELECT needs_review FROM tasks WHERE id = ?", Boolean.class, taskId);
    }

    /** key는 이 파일이 정한 고정 문자열만 쓴다. */
    private String auditCount(String templateId, String key) {
        return jdbc.queryForObject(
                "SELECT changes->>'" + key + "' FROM audit_logs"
                        + " WHERE action = 'TEMPLATE_UPDATE' AND target_id = ?",
                String.class, templateId);
    }

    @Test
    @DisplayName("템플릿을 고치면 미완료 할 일만 따라가고 완료는 그대로다")
    void 미완료_할_일만_따라간다() throws Exception {
        MockHttpSession session = admin();
        Created template = createTemplate(session);
        Long open = insertTask(insertCourse("C-P1"), template.id(), "수강생 등록", false);
        Long done = insertTask(insertCourse("C-P2"), template.id(), "수강생 등록", true);

        // 월요일 + 4일은 금요일이라 당겨지지 않는다
        patchTemplate(session, template,
                "\"name\":\"수강생 등록(변경)\",\"offset\":4,\"needsReview\":true");

        assertThat(titleOf(open)).isEqualTo("수강생 등록(변경)");
        assertThat(needsReviewOf(open)).isTrue();
        assertThat(offsetOf(open)).isEqualTo(4);
        assertThat(rawOf(open)).isEqualTo(START.plusDays(4));
        assertThat(dueOf(open)).isEqualTo(START.plusDays(4));

        assertThat(titleOf(done)).isEqualTo("수강생 등록");
        assertThat(needsReviewOf(done)).isFalse();
        assertThat(offsetOf(done)).isEqualTo(3);
        assertThat(dueOf(done)).isEqualTo(START.plusDays(3));

        assertThat(auditCount(template.id(), "updatedTasks")).isEqualTo("1");
        assertThat(auditCount(template.id(), "mismatchedDone")).isEqualTo("1");
        assertThat(auditCount(template.id(), "skippedBaseTypeChange")).isEqualTo("0");
    }

    @Test
    @DisplayName("영역을 바꾸면 미완료 할 일의 담당자를 새 영역 담당자로 다시 맞춘다")
    void 영역을_바꾸면_담당자를_다시_맞춘다() throws Exception {
        // 같은 사업에서 쓸 수 있는 영역으로 맞춘다
        jdbc.update("UPDATE areas SET business_id = ?, active = true WHERE code = 'TAREA2'",
                idOf("businesses", "TBIZ"));
        MockHttpSession session = admin();
        Created template = createTemplate(session);
        Long courseId = insertCourse("C-P1");
        Long open = insertTask(courseId, template.id(), "수강생 등록", false);
        jdbc.update("INSERT INTO course_assignees (course_id, area_id, user_id) VALUES (?, ?, ?)",
                courseId, idOf("areas", "TAREA1"), userId("t-active@example.com"));
        jdbc.update("INSERT INTO course_assignees (course_id, area_id, user_id) VALUES (?, ?, ?)",
                courseId, idOf("areas", "TAREA2"), userId("t-lead1@example.com"));
        jdbc.update("INSERT INTO task_assignees (task_id, user_id) VALUES (?, ?)",
                open, userId("t-active@example.com"));

        patchTemplate(session, template,
                "\"areaId\":\"%d\"".formatted(idOf("areas", "TAREA2")));

        assertThat(jdbc.queryForObject("SELECT area_id FROM tasks WHERE id = ?", Long.class, open))
                .isEqualTo(idOf("areas", "TAREA2"));
        assertThat(jdbc.queryForList(
                "SELECT user_id FROM task_assignees WHERE task_id = ? ORDER BY user_id",
                Long.class, open))
                .containsExactly(userId("t-lead1@example.com"));
    }

    @Test
    @DisplayName("시작일 기준에서 종료일 기준으로 바꾸면 종료일부터 마감을 다시 계산한다")
    void 시작일에서_종료일_기준으로_옮긴다() throws Exception {
        MockHttpSession session = admin();
        Created template = createTemplate(session);
        Long open = insertTask(insertCourse("C-P1"), template.id(), "수강생 등록", false);

        patchTemplate(session, template, "\"base\":\"END\",\"offset\":5");

        // 종료일(수요일) + 5일은 월요일이다
        assertThat(jdbc.queryForObject("SELECT base_type FROM tasks WHERE id = ?", String.class, open))
                .isEqualTo("END");
        assertThat(jdbc.queryForObject("SELECT base_date FROM tasks WHERE id = ?", LocalDate.class, open))
                .isEqualTo(END);
        assertThat(offsetOf(open)).isEqualTo(5);
        assertThat(dueOf(open)).isEqualTo(END.plusDays(5));
        assertThat(auditCount(template.id(), "updatedTasks")).isEqualTo("1");
        assertThat(auditCount(template.id(), "skippedBaseTypeChange")).isEqualTo("0");
    }

    /** 월 주기 할 일이다. 4월 주기 종료일(목요일) + 3일이 일요일이라 금요일로 당겨져 있다. */
    private Long insertCycleTask(Long courseId, String templateId, String title) {
        jdbc.update("""
                INSERT INTO tasks
                    (business_id, course_id, template_id, area_id, title, needs_review, cycle_no,
                     cycle_start, cycle_end, base_date, offset_days, raw_date, due_date,
                     shift_reasons, status, base_type)
                VALUES (?, ?, ?, ?, ?, false, 1, ?, ?, ?, 3, ?, ?, '{SUNDAY}', 'TODO', 'CYCLE_END')
                """,
                idOf("businesses", "TBIZ"), courseId, Long.parseLong(templateId),
                idOf("areas", "TAREA1"), title,
                java.sql.Date.valueOf(CYCLE_START_DATE), java.sql.Date.valueOf(CYCLE_END_DATE),
                java.sql.Date.valueOf(CYCLE_END_DATE),
                java.sql.Date.valueOf(CYCLE_END_DATE.plusDays(3)),
                java.sql.Date.valueOf(CYCLE_END_DATE.plusDays(1)));
        return jdbc.queryForObject(
                "SELECT id FROM tasks WHERE course_id = ? AND template_id = ?",
                Long.class, courseId, Long.parseLong(templateId));
    }

    @Test
    @DisplayName("월 주기에서 시작일 기준으로 바꾸면 옮기지 않고 건수만 남긴다")
    void 월_주기와_오가는_변경은_옮기지_않는다() throws Exception {
        MockHttpSession session = admin();
        Created template = createTemplate(session, "CYCLE_END");
        Long open = insertCycleTask(insertCourse("C-P1"), template.id(), "수강생 등록");

        patchTemplate(session, template, "\"base\":\"START\"");

        assertThat(jdbc.queryForObject("SELECT base_type FROM tasks WHERE id = ?", String.class, open))
                .isEqualTo("CYCLE_END");
        assertThat(dueOf(open)).isEqualTo(CYCLE_END_DATE.plusDays(1));
        assertThat(auditCount(template.id(), "updatedTasks")).isEqualTo("0");
        assertThat(auditCount(template.id(), "skippedBaseTypeChange")).isEqualTo("1");
    }

    @Test
    @DisplayName("월 주기 할 일도 offset을 따라 마감을 다시 계산한다")
    void 월_주기_할_일도_따라간다() throws Exception {
        MockHttpSession session = admin();
        Created template = createTemplate(session, "CYCLE_END");
        Long open = insertCycleTask(insertCourse("C-P1"), template.id(), "수강생 등록");

        patchTemplate(session, template, "\"offset\":0");

        assertThat(offsetOf(open)).isEqualTo(0);
        assertThat(rawOf(open)).isEqualTo(CYCLE_END_DATE);
        assertThat(dueOf(open)).isEqualTo(CYCLE_END_DATE);
    }

    @Test
    @DisplayName("과정 길이에 맞는 offset으로 마감을 다시 계산한다")
    void 장기_단기_offset을_가려_쓴다() throws Exception {
        MockHttpSession session = admin();
        Created template = createTemplate(session);
        Long longTask = insertTask(insertCourse("C-P1", "LONG"), template.id(), "수강생 등록", false);
        Long shortTask = insertTask(insertCourse("C-P2", "SHORT"), template.id(), "수강생 등록", false);

        patchTemplate(session, template, "\"offsetLong\":1,\"offsetShort\":2");

        assertThat(offsetOf(longTask)).isEqualTo(1);
        assertThat(dueOf(longTask)).isEqualTo(START.plusDays(1));
        assertThat(offsetOf(shortTask)).isEqualTo(2);
        assertThat(dueOf(shortTask)).isEqualTo(START.plusDays(2));
    }

    @Test
    @DisplayName("새 offset이 주말에 걸리면 앞 영업일로 당기고 사유를 남긴다")
    void 주말에_걸리면_당긴다() throws Exception {
        MockHttpSession session = admin();
        Created template = createTemplate(session);
        Long open = insertTask(insertCourse("C-P1"), template.id(), "수강생 등록", false);

        // 월요일 + 5일은 토요일이다
        patchTemplate(session, template, "\"offset\":5");

        assertThat(rawOf(open)).isEqualTo(START.plusDays(5));
        assertThat(dueOf(open)).isEqualTo(START.plusDays(4));
        assertThat(jdbc.queryForObject(
                "SELECT shift_reasons::text FROM tasks WHERE id = ?", String.class, open))
                .contains("SATURDAY");
    }

    @Test
    @DisplayName("종료일 기준에서 시작일 기준으로 바꾸면 시작일부터 마감을 다시 계산한다")
    void 종료일_기준에서_시작일로_옮긴다() throws Exception {
        MockHttpSession session = admin();
        Created template = createTemplate(session, "END");
        Long open = insertTask(insertCourse("C-P1"), template.id(), "수강생 등록", false);
        // 종료일(수요일) + 3일은 토요일이라 금요일로 당겨져 있는 종료일 기준 할 일이다
        jdbc.update("""
                UPDATE tasks SET base_type = 'END', base_date = ?, raw_date = ?, due_date = ?
                 WHERE id = ?
                """, java.sql.Date.valueOf(END), java.sql.Date.valueOf(END.plusDays(3)),
                java.sql.Date.valueOf(END.plusDays(2)), open);

        patchTemplate(session, template, "\"base\":\"START\"");

        assertThat(jdbc.queryForObject("SELECT base_type FROM tasks WHERE id = ?", String.class, open))
                .isEqualTo("START");
        assertThat(jdbc.queryForObject("SELECT base_date FROM tasks WHERE id = ?", LocalDate.class, open))
                .isEqualTo(START);
        assertThat(dueOf(open)).isEqualTo(START.plusDays(3));
    }

    @Test
    @DisplayName("새 원래 날짜가 회사 휴무일이면 앞 영업일로 당기고 사유를 남긴다")
    void 휴무일에_걸리면_당긴다() throws Exception {
        MockHttpSession session = admin();
        Created template = createTemplate(session);
        Long open = insertTask(insertCourse("C-P1"), template.id(), "수강생 등록", false);
        // 월요일 + 4일은 금요일이고, 그날을 회사 휴무일로 둔다
        jdbc.update("INSERT INTO holidays (holiday_date, name, source) VALUES (?, '휴일 1', 'MANUAL')",
                java.sql.Date.valueOf(START.plusDays(4)));

        patchTemplate(session, template, "\"offset\":4");

        assertThat(rawOf(open)).isEqualTo(START.plusDays(4));
        assertThat(dueOf(open)).isEqualTo(START.plusDays(3));
        assertThat(jdbc.queryForObject(
                "SELECT shift_reasons::text FROM tasks WHERE id = ?", String.class, open))
                .contains("COMPANY_HOLIDAY");
    }
}
