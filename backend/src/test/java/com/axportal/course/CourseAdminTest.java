package com.axportal.course;

import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CRS03 등록과 CRS04 수정.
 *
 * 쓰는 과정 기간은 2026-03-02(월) ~ 2026-06-30(화)이다. 주기는 넷으로 나뉜다.
 *   1  03-02 ~ 04-01   2  04-02 ~ 05-01   3  05-02 ~ 06-01   4  06-02 ~ 06-30
 *
 * 템플릿은 픽스처에 없어 테스트마다 필요한 것만 직접 넣는다. 템플릿 API를 거치면
 * 그쪽이 깨졌을 때 과정 테스트까지 같이 빨개져 원인이 안 갈린다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class CourseAdminTest {

    private static final String START = "2026-03-02";
    private static final String END = "2026-06-30";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;

    /**
     * JPA 1차 캐시를 비운다.
     *
     * 테스트가 한 트랜잭션 안에서 돌아, 앞서 만든 Task 엔티티가 영속성 컨텍스트에
     * 그대로 남는다. jdbc로 행을 고쳐도 서비스가 캐시의 옛 엔티티를 받아 바뀐 줄
     * 모른다. 비워 두면 DB에서 다시 읽는다.
     *
     * 실제 요청은 요청마다 영속성 컨텍스트가 새로 만들어져 이런 일이 없다.
     */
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

    private MockHttpSession loginAsAdmin() throws Exception {
        return login("t-admin@example.com", "테스트관리자");
    }

    private Long idOf(String table, String code) {
        return jdbc.queryForObject("SELECT id FROM " + table + " WHERE code = ?", Long.class, code);
    }

    private Long userId(String email) {
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    /**
     * 다른 사업과 그 사업 조직에 속한 활성 사용자를 하나 넣는다.
     * 픽스처에는 사업이 하나뿐이라 사업 대조를 보려면 여기서 만들어야 한다.
     */
    private Long insertUserOfOtherBusiness(String email) {
        jdbc.update("""
                INSERT INTO businesses (code, name, display_order, active)
                VALUES ('OBIZ', '다른 사업', 9, true)
                """);
        jdbc.update("""
                INSERT INTO org_units (business_id, code, name, display_order, active, is_public)
                VALUES ((SELECT id FROM businesses WHERE code = 'OBIZ'),
                        'OORG', '다른 조직', 9, true, false)
                """);
        jdbc.update("""
                INSERT INTO users (name, email, provider, provider_id, status, org_unit_id)
                VALUES ('다른사업사용자', ?, 'TEST', ?, 'ACTIVE',
                        (SELECT id FROM org_units WHERE code = 'OORG'))
                """, email, email);
        return userId(email);
    }

    /**
     * 소속도 역할도 없는 활성 사용자를 하나 넣는다.
     * 어느 사업에도 닿지 않아 배정 대상이 아니다.
     */
    private Long insertUserWithoutBusiness(String email) {
        jdbc.update("""
                INSERT INTO users (name, email, provider, provider_id, status, org_unit_id)
                VALUES ('떠돌이사용자', ?, 'TEST', ?, 'ACTIVE', NULL)
                """, email, email);
        return userId(email);
    }

    /** 템플릿을 하나 넣는다. tags는 비우고 리더 확인도 끈다. */
    private void insertTemplate(String key, String base, int offsetDays, String areaCode) {
        jdbc.update("""
                INSERT INTO task_templates
                    (business_id, template_key, name, stage, area_id, tags,
                     base_type, offset_days, needs_review, active)
                VALUES (?, ?, ?, '등록', ?, '{}', ?, ?, false, true)
                """,
                idOf("businesses", "TBIZ"), key, "예시 할 일 " + key,
                idOf("areas", areaCode), base, offsetDays);
    }

    /** lengthType은 일부러 기간과 다를 수 있는 LONG을 보낸다. 서버가 요청값을 무시하는지 보기 위해서다. */
    private String courseBody(String externalKey, String startDate, String endDate,
                              String assigneesJson) {
        return """
                {"businessId":"%d","externalKey":"%s","name":"예시 과정","startDate":"%s",
                 "endDate":"%s","capacity":30,"lengthType":"LONG","orgUnitId":"%d",
                 "assignees":%s}"""
                .formatted(idOf("businesses", "TBIZ"), externalKey, startDate, endDate,
                        idOf("org_units", "TORG1"), assigneesJson);
    }

    private record Created(String id, int version, int generated) {
    }

    private Created create(MockHttpSession session, String externalKey, String assigneesJson)
            throws Exception {
        MvcResult result = mockMvc.perform(post("/api/admin/courses")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseBody(externalKey, START, END, assigneesJson))
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andReturn();

        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        return new Created(JsonPath.read(body, "$.course.id"),
                JsonPath.read(body, "$.course.version"),
                JsonPath.read(body, "$.generatedTaskCount"));
    }

    private long taskCount(String courseId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM tasks WHERE course_id = ?", Long.class, Long.valueOf(courseId));
    }

    // =====================================================
    // CRS03 등록
    // =====================================================

    @Test
    @DisplayName("관리자는 과정을 만든다")
    void 과정을_만든다() throws Exception {
        MockHttpSession session = loginAsAdmin();

        mockMvc.perform(post("/api/admin/courses")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseBody("C-0001", START, END, "[]"))
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.course.externalKey").value("C-0001"))
                // 요청은 LONG을 보냈지만 기간이 121일이라 서버가 SHORT로 정한다
                .andExpect(jsonPath("$.course.lengthType").value("SHORT"))
                .andExpect(jsonPath("$.course.capacity").value(30))
                .andExpect(jsonPath("$.course.startDate").value(START))
                // 템플릿이 없으면 할 일도 없다
                .andExpect(jsonPath("$.generatedTaskCount").value(0));
    }

    @Test
    @DisplayName("템플릿이 있으면 할 일이 함께 만들어진다")
    void 할_일이_함께_생긴다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        insertTemplate("TPL-S", "START", 3, "TAREA1");
        insertTemplate("TPL-E", "END", 10, "TAREA1");

        Created created = create(session, "C-0001", "[]");

        assertGenerated(created, 2);
        // 03-02 월 + 3일 = 03-05 목, 06-30 화 + 10일 = 07-10 금. 둘 다 평일이라 그대로다
        assertDue(created.id(), "TPL-S", "2026-03-05");
        assertDue(created.id(), "TPL-E", "2026-07-10");
    }

    @Test
    @DisplayName("월 주기 템플릿은 주기마다 할 일을 만든다")
    void 주기마다_할_일이_생긴다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        insertTemplate("TPL-C", "CYCLE_END", 0, "TAREA1");

        Created created = create(session, "C-0001", "[]");

        assertGenerated(created, 4);
        Integer maxCycle = jdbc.queryForObject(
                "SELECT max(cycle_no) FROM tasks WHERE course_id = ?",
                Integer.class, Long.valueOf(created.id()));
        assertThat(maxCycle).isEqualTo(4);
    }

    @Test
    @DisplayName("상시 업무는 마감 없이 만들어진다")
    void 상시_업무는_마감이_없다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        insertTemplate("TPL-A", "ALWAYS", 0, "TAREA1");

        Created created = create(session, "C-0001", "[]");

        assertGenerated(created, 1);
        Long withDue = jdbc.queryForObject(
                "SELECT count(*) FROM tasks WHERE course_id = ? AND due_date IS NOT NULL",
                Long.class, Long.valueOf(created.id()));
        assertThat(withDue).isZero();
    }

    @Test
    @DisplayName("배정한 담당자가 할 일에도 붙는다")
    void 담당자가_할_일에_붙는다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        insertTemplate("TPL-S", "START", 3, "TAREA1");
        String assignees = """
                [{"areaId":"%d","userIds":["%d"]}]"""
                .formatted(idOf("areas", "TAREA1"), userId("t-active@example.com"));

        Created created = create(session, "C-0001", assignees);

        Long rows = jdbc.queryForObject("""
                SELECT count(*) FROM task_assignees ta
                  JOIN tasks t ON t.id = ta.task_id
                 WHERE t.course_id = ?
                """, Long.class, Long.valueOf(created.id()));
        assertThat(rows).isEqualTo(1);
    }

    @Test
    @DisplayName("다른 영역의 템플릿에는 담당자가 붙지 않는다")
    void 다른_영역은_배정되지_않는다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        insertTemplate("TPL-S", "START", 3, "TAREA2");
        String assignees = """
                [{"areaId":"%d","userIds":["%d"]}]"""
                .formatted(idOf("areas", "TAREA1"), userId("t-active@example.com"));

        Created created = create(session, "C-0001", assignees);

        Long rows = jdbc.queryForObject("""
                SELECT count(*) FROM task_assignees ta
                  JOIN tasks t ON t.id = ta.task_id
                 WHERE t.course_id = ?
                """, Long.class, Long.valueOf(created.id()));
        assertThat(rows).isZero();
    }

    @Test
    @DisplayName("같은 사업에 같은 외부 키는 409다")
    void 외부_키_중복은_거부한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        create(session, "C-0001", "[]");

        mockMvc.perform(post("/api/admin/courses")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseBody("C-0001", START, END, "[]"))
                        .with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("EXTERNAL_KEY_EXISTS"));
    }

    @Test
    @DisplayName("다른 사업이 쓰는 외부 키도 409다")
    void 다른_사업의_외부_키도_거부한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        insertUserOfOtherBusiness("other-key-owner@example.com");
        jdbc.update("""
                INSERT INTO courses (business_id, external_key, name, start_date, end_date,
                                     capacity, length_type, org_unit_id)
                VALUES ((SELECT id FROM businesses WHERE code = 'OBIZ'), 'C-0001',
                        '다른 사업 과정', '2026-01-05', '2026-02-27', 20, 'SHORT',
                        (SELECT id FROM org_units WHERE code = 'OORG'))
                """);

        mockMvc.perform(post("/api/admin/courses")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseBody("C-0001", START, END, "[]"))
                        .with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("EXTERNAL_KEY_EXISTS"));
    }

    @Test
    @DisplayName("종료일이 시작일보다 빠르면 422다")
    void 뒤집힌_기간은_거부한다() throws Exception {
        MockHttpSession session = loginAsAdmin();

        mockMvc.perform(post("/api/admin/courses")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseBody("C-0001", END, START, "[]"))
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("endDate"));
    }

    @Test
    @DisplayName("활성이 아닌 사용자는 배정할 수 없다")
    void 비활성_사용자는_거부한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        String assignees = """
                [{"areaId":"%d","userIds":["%d"]}]"""
                .formatted(idOf("areas", "TAREA1"), userId("t-pending1@example.com"));

        mockMvc.perform(post("/api/admin/courses")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseBody("C-0001", START, END, assignees))
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("INACTIVE"));
    }

    @Test
    @DisplayName("다른 사업의 사용자는 배정할 수 없다")
    void 다른_사업_사용자는_거부한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        Long otherUserId = insertUserOfOtherBusiness("t-other@example.com");
        reload();
        String assignees = """
                [{"areaId":"%d","userIds":["%d"]}]"""
                .formatted(idOf("areas", "TAREA1"), otherUserId);

        mockMvc.perform(post("/api/admin/courses")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseBody("C-0001", START, END, assignees))
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("BUSINESS_MISMATCH"));
    }

    @Test
    @DisplayName("소속이 없는 관리자도 배정할 수 있다")
    void 소속_없는_사용자는_배정된다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        // 관리자는 org_unit_id가 비어 있다. 소속이 아니라 GLOBAL 역할로 통과한다
        String assignees = """
                [{"areaId":"%d","userIds":["%d"]}]"""
                .formatted(idOf("areas", "TAREA1"), userId("t-admin@example.com"));

        mockMvc.perform(post("/api/admin/courses")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseBody("C-0001", START, END, assignees))
                        .with(csrf()))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("소속도 역할도 없는 사용자는 배정할 수 없다")
    void 사업에_닿지_않는_사용자는_거부한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        Long strayUserId = insertUserWithoutBusiness("t-stray@example.com");
        reload();
        String assignees = """
                [{"areaId":"%d","userIds":["%d"]}]"""
                .formatted(idOf("areas", "TAREA1"), strayUserId);

        mockMvc.perform(post("/api/admin/courses")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseBody("C-0001", START, END, assignees))
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("BUSINESS_MISMATCH"));
    }

    @Test
    @DisplayName("폐쇄된 조직에는 과정을 만들 수 없다")
    void 폐쇄_조직에는_만들_수_없다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        // courseBody가 쓰는 조직을 폐쇄로 바꾼다
        jdbc.update("UPDATE org_units SET is_public = true WHERE code = 'TORG1'");
        reload();

        mockMvc.perform(post("/api/admin/courses")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseBody("C-0001", START, END, "[]"))
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("CLOSED"));
    }

    @Test
    @DisplayName("같은 영역이 두 번 오면 422다")
    void 영역_중복은_거부한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        Long areaId = idOf("areas", "TAREA1");
        String assignees = """
                [{"areaId":"%d","userIds":[]},{"areaId":"%d","userIds":[]}]"""
                .formatted(areaId, areaId);

        mockMvc.perform(post("/api/admin/courses")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseBody("C-0001", START, END, assignees))
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("DUPLICATE"));
    }

    @Test
    @DisplayName("관리자가 아니면 만들 수 없다")
    void 리더는_만들_수_없다() throws Exception {
        MockHttpSession session = login("t-lead1@example.com", "테스트리더1");

        mockMvc.perform(post("/api/admin/courses")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseBody("C-0001", START, END, "[]"))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    // =====================================================
    // CRS04 수정
    // =====================================================

    @Test
    @DisplayName("종료일을 바꾸면 미완료 마감만 다시 계산한다")
    void 종료일_변경을_재계산한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        insertTemplate("TPL-E", "END", 10, "TAREA1");
        Created created = create(session, "C-0001", "[]");
        assertDue(created.id(), "TPL-E", "2026-07-10");

        mockMvc.perform(patch("/api/admin/courses/" + created.id())
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"endDate":"2026-07-31","version":%d}"""
                                .formatted(created.version()))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.course.endDate").value("2026-07-31"))
                .andExpect(jsonPath("$.recalculatedCount").value(1))
                .andExpect(jsonPath("$.preservedCompletedCount").value(0));

        // 07-31 금 + 10일 = 08-10 월
        assertDue(created.id(), "TPL-E", "2026-08-10");
    }

    @Test
    @DisplayName("시작일을 바꾸면 START와 주기 마감이 함께 움직이고 완료 건은 그대로다")
    void 시작일_변경을_재계산한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        insertTemplate("TPL-S", "START", 3, "TAREA1");
        insertTemplate("TPL-C", "CYCLE_END", 0, "TAREA1");
        insertTemplate("TPL-D", "START", 10, "TAREA1");
        Created created = create(session, "C-0001", "[]");
        assertDue(created.id(), "TPL-S", "2026-03-05");
        assertThat(cycleDue(created.id(), 1)).isEqualTo("2026-04-01");
        assertDue(created.id(), "TPL-D", "2026-03-12");

        // TPL-D만 완료로 돌려 둔다. 시작일이 옮겨져도 이 마감은 지켜져야 한다
        jdbc.update("""
                UPDATE tasks SET status = 'DONE', completed_by = ?, completed_at = now()
                 WHERE course_id = ?
                   AND template_id = (SELECT id FROM task_templates WHERE template_key = 'TPL-D')
                """, userId("t-active@example.com"), Long.valueOf(created.id()));
        reload();

        mockMvc.perform(patch("/api/admin/courses/" + created.id())
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"startDate":"2026-03-09","version":%d}"""
                                .formatted(created.version()))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.course.startDate").value("2026-03-09"))
                .andExpect(jsonPath("$.preservedCompletedCount").value(1));

        // 03-09(월) + 3일 = 03-12(목)
        assertDue(created.id(), "TPL-S", "2026-03-12");
        // 1주기가 03-02~04-01에서 03-09~04-08로 밀린다
        assertThat(cycleDue(created.id(), 1)).isEqualTo("2026-04-08");
        // 완료한 TPL-D는 옮겨졌다면 03-19가 된다. 원 마감 03-12를 그대로 지킨다
        assertDue(created.id(), "TPL-D", "2026-03-12");
    }

    @Test
    @DisplayName("일정을 바꾸면 감사 로그에 이전 값과 재계산 건수가 남는다")
    void 일정_변경_이력을_남긴다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        insertTemplate("TPL-E", "END", 10, "TAREA1");
        Created created = create(session, "C-0001", "[]");

        mockMvc.perform(patch("/api/admin/courses/" + created.id())
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"endDate":"2026-07-31","version":%d}"""
                                .formatted(created.version()))
                        .with(csrf()))
                .andExpect(status().isOk());

        assertThat(changeOf(created.id(), "endDateBefore")).isEqualTo("2026-06-30");
        assertThat(changeOf(created.id(), "endDateAfter")).isEqualTo("2026-07-31");
        assertThat(changeOf(created.id(), "startDateBefore")).isEqualTo("2026-03-02");
        assertThat(changeOf(created.id(), "recalculated")).isEqualTo("1");
    }

    @Test
    @DisplayName("이름만 바꾸면 변경 이력은 남기지 않는다")
    void 이름만_바꾸면_이력이_없다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        Created created = create(session, "C-0001", "[]");

        mockMvc.perform(patch("/api/admin/courses/" + created.id())
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"새 이름","version":%d}""".formatted(created.version()))
                        .with(csrf()))
                .andExpect(status().isOk());

        // 일정이 그대로면 적을 변경이 없다. 빈 값을 넣어 두면 읽는 쪽이 헷갈린다
        assertThat(changeOf(created.id(), "endDateBefore")).isNull();
    }

    @Test
    @DisplayName("완료한 할 일은 원 마감을 지킨다")
    void 완료_건은_원_마감을_지킨다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        insertTemplate("TPL-E", "END", 10, "TAREA1");
        Created created = create(session, "C-0001", "[]");
        jdbc.update("""
                UPDATE tasks SET status = 'DONE', completed_by = ?, completed_at = now()
                 WHERE course_id = ?
                """, userId("t-active@example.com"), Long.valueOf(created.id()));
        reload();

        mockMvc.perform(patch("/api/admin/courses/" + created.id())
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"endDate":"2026-07-31","version":%d}"""
                                .formatted(created.version()))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recalculatedCount").value(0))
                .andExpect(jsonPath("$.preservedCompletedCount").value(1));

        assertDue(created.id(), "TPL-E", "2026-07-10");
    }

    @Test
    @DisplayName("이름만 보내면 기간과 마감은 그대로다")
    void 보내지_않은_필드는_유지된다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        insertTemplate("TPL-E", "END", 10, "TAREA1");
        Created created = create(session, "C-0001", "[]");

        mockMvc.perform(patch("/api/admin/courses/" + created.id())
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"이름만 바꾼 과정","version":%d}"""
                                .formatted(created.version()))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.course.name").value("이름만 바꾼 과정"))
                .andExpect(jsonPath("$.course.endDate").value(END))
                .andExpect(jsonPath("$.recalculatedCount").value(0));

        assertDue(created.id(), "TPL-E", "2026-07-10");
    }

    @Test
    @DisplayName("version이 다르면 409다")
    void 버전이_다르면_거부한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        Created created = create(session, "C-0001", "[]");

        mockMvc.perform(patch("/api/admin/courses/" + created.id())
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"새 이름","version":%d}"""
                                .formatted(created.version() + 1))
                        .with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("VERSION_CONFLICT"));
    }

    @Test
    @DisplayName("없는 과정은 404다")
    void 없는_과정은_404다() throws Exception {
        MockHttpSession session = loginAsAdmin();

        mockMvc.perform(patch("/api/admin/courses/999999")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"새 이름","version":1}""")
                        .with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("관리자가 아니면 수정할 수 없다")
    void 리더는_수정할_수_없다() throws Exception {
        Created created = create(loginAsAdmin(), "C-0001", "[]");
        MockHttpSession leader = login("t-lead1@example.com", "테스트리더1");

        mockMvc.perform(patch("/api/admin/courses/" + created.id())
                        .session(leader)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"새 이름","version":%d}"""
                                .formatted(created.version()))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    // =====================================================
    // 길이 구분(장기·단기)은 기간으로 서버가 정한다
    // =====================================================

    /**
     * sentType은 요청에 실어 보낼 lengthType이다. null이면 필드를 뺀다.
     * 서버가 요청값을 무시하는지 보려고, 기대하는 결과와 다른 값을 일부러 보낸다.
     */
    private ResultActions createCourse(MockHttpSession session, String externalKey,
                                       String startDate, String endDate,
                                       String sentType) throws Exception {
        String body = courseBody(externalKey, startDate, endDate, "[]");
        String sent = sentType == null ? "" : "\"lengthType\":\"" + sentType + "\",";
        return mockMvc.perform(post("/api/admin/courses")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.replace("\"lengthType\":\"LONG\",", sent))
                        .with(csrf()))
                .andExpect(status().isCreated());
    }

    private Created createWithPeriod(MockHttpSession session, String externalKey,
                                     String startDate, String endDate) throws Exception {
        MvcResult result = createCourse(session, externalKey, startDate, endDate, "LONG")
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        return new Created(JsonPath.read(body, "$.course.id"),
                JsonPath.read(body, "$.course.version"),
                JsonPath.read(body, "$.generatedTaskCount"));
    }

    private ResultActions patchCourse(MockHttpSession session, Created created,
                                      String fieldsJson) throws Exception {
        return mockMvc.perform(patch("/api/admin/courses/" + created.id())
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{" + fieldsJson + ",\"version\":" + created.version() + "}")
                        .with(csrf()))
                .andExpect(status().isOk());
    }

    /** END 템플릿 하나를 넣고 장기·단기 offset을 따로 둔다. */
    private void insertLengthTemplate(String key, int offsetDays, int offsetLong, int offsetShort) {
        insertTemplate(key, "END", offsetDays, "TAREA1");
        jdbc.update("""
                UPDATE task_templates SET offset_days_long = ?, offset_days_short = ?
                 WHERE template_key = ?
                """, offsetLong, offsetShort, key);
    }

    private int offsetOf(String courseId, String templateKey) {
        return jdbc.queryForObject("""
                SELECT t.offset_days FROM tasks t
                  JOIN task_templates tt ON tt.id = t.template_id
                 WHERE t.course_id = ? AND tt.template_key = ?
                """, Integer.class, Long.valueOf(courseId), templateKey);
    }

    private void completeAll(String courseId) {
        jdbc.update("""
                UPDATE tasks SET status = 'DONE', completed_by = ?, completed_at = now()
                 WHERE course_id = ?
                """, userId("t-active@example.com"), Long.valueOf(courseId));
        reload();
    }

    @Test
    @DisplayName("시작일과 종료일을 포함해 180일이면 장기, 179일이면 단기다")
    void 경계는_180일이다() throws Exception {
        MockHttpSession session = loginAsAdmin();

        // 03-02 ~ 08-28은 시작일과 종료일을 포함해 180일이다. 반대 값을 보내도 장기다
        createCourse(session, "C-0001", "2026-03-02", "2026-08-28", "SHORT")
                .andExpect(jsonPath("$.course.lengthType").value("LONG"));
        // 03-02 ~ 08-27은 179일이다. 반대 값을 보내도 단기다
        createCourse(session, "C-0002", "2026-03-02", "2026-08-27", "LONG")
                .andExpect(jsonPath("$.course.lengthType").value("SHORT"));
    }

    @Test
    @DisplayName("운영 측 질의응답 예시 기간은 장기다")
    void 질의응답_예시는_장기다() throws Exception {
        MockHttpSession session = loginAsAdmin();

        // 2027-01-31 ~ 2027-07-31은 182일이다
        createCourse(session, "C-0001", "2027-01-31", "2027-07-31", "SHORT")
                .andExpect(jsonPath("$.course.lengthType").value("LONG"));
    }

    @Test
    @DisplayName("요청에 과정 유형이 없어도 등록된다")
    void 유형_없이도_등록된다() throws Exception {
        MockHttpSession session = loginAsAdmin();

        createCourse(session, "C-0001", START, END, null)
                .andExpect(jsonPath("$.course.lengthType").value("SHORT"));
    }

    @Test
    @DisplayName("수정 요청의 과정 유형은 무시한다")
    void 수정_요청의_유형은_무시한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        Created created = create(session, "C-0001", "[]");

        patchCourse(session, created, "\"name\":\"새 이름\",\"lengthType\":\"LONG\"")
                .andExpect(jsonPath("$.course.lengthType").value("SHORT"));
    }

    @Test
    @DisplayName("단기에서 장기가 되면 미완료 마감을 장기 offset으로 다시 계산한다")
    void 단기에서_장기가_되면_장기_offset으로_재계산한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        insertLengthTemplate("TPL-E", 10, 20, 5);
        // 03-02 ~ 08-27은 179일이라 단기다. 08-27 목 + 5일 = 09-01 화
        Created created = createWithPeriod(session, "C-0001", "2026-03-02", "2026-08-27");
        assertDue(created.id(), "TPL-E", "2026-09-01");
        assertThat(offsetOf(created.id(), "TPL-E")).isEqualTo(5);

        // 종료일을 하루 늦추면 180일이라 장기가 된다. 08-28 금 + 20일 = 09-17 목
        patchCourse(session, created, "\"endDate\":\"2026-08-28\"")
                .andExpect(jsonPath("$.course.lengthType").value("LONG"))
                .andExpect(jsonPath("$.recalculatedCount").value(1));

        assertDue(created.id(), "TPL-E", "2026-09-17");
        assertThat(offsetOf(created.id(), "TPL-E")).isEqualTo(20);
        assertThat(changeOf(created.id(), "lengthBefore")).isEqualTo("SHORT");
        assertThat(changeOf(created.id(), "lengthAfter")).isEqualTo("LONG");
    }

    @Test
    @DisplayName("구분이 바뀌어도 완료한 할 일은 원 마감과 offset을 지킨다")
    void 구분이_바뀌어도_완료_건은_유지한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        insertLengthTemplate("TPL-E", 10, 20, 5);
        Created created = createWithPeriod(session, "C-0001", "2026-03-02", "2026-08-27");
        completeAll(created.id());

        patchCourse(session, created, "\"endDate\":\"2026-08-28\"")
                .andExpect(jsonPath("$.course.lengthType").value("LONG"))
                .andExpect(jsonPath("$.recalculatedCount").value(0))
                .andExpect(jsonPath("$.preservedCompletedCount").value(1));

        assertDue(created.id(), "TPL-E", "2026-09-01");
        assertThat(offsetOf(created.id(), "TPL-E")).isEqualTo(5);
    }

    @Test
    @DisplayName("구분이 그대로면 offset을 다시 고르지 않는다")
    void 구분이_그대로면_offset을_유지한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        insertLengthTemplate("TPL-E", 10, 20, 5);
        Created created = createWithPeriod(session, "C-0001", "2026-03-02", "2026-08-27");
        // 생성 뒤에 템플릿 offset이 바뀌어도, 구분이 그대로인 일정 변경은 생성 시점 값을 쓴다
        jdbc.update("UPDATE task_templates SET offset_days_short = 7 WHERE template_key = 'TPL-E'");
        reload();

        // 08-26 수 + 5일 = 08-31 월. 기간은 178일이라 여전히 단기다
        patchCourse(session, created, "\"endDate\":\"2026-08-26\"")
                .andExpect(jsonPath("$.course.lengthType").value("SHORT"));

        assertDue(created.id(), "TPL-E", "2026-08-31");
        assertThat(offsetOf(created.id(), "TPL-E")).isEqualTo(5);
    }

    private void assertGenerated(Created created, int expected) {
        assertThat(created.generated()).isEqualTo(expected);
        assertThat(taskCount(created.id())).isEqualTo(expected);
    }

    /** 그 템플릿으로 만든 할 일의 마감을 본다. */
    /** 감사 로그의 changes(jsonb)에서 항목 하나를 꺼낸다. */
    private String changeOf(String courseId, String key) {
        return jdbc.queryForObject("""
                SELECT changes ->> ? FROM audit_logs
                 WHERE action = 'COURSE_UPDATE' AND target_type = 'COURSE' AND target_id = ?
                """, String.class, key, courseId);
    }

    /** 주기 할 일은 템플릿 하나에 여러 건이라 주기 번호로 집어낸다. */
    private String cycleDue(String courseId, int cycleNo) {
        return jdbc.queryForObject("""
                SELECT t.due_date::text FROM tasks t
                  JOIN task_templates tt ON tt.id = t.template_id
                 WHERE t.course_id = ? AND tt.template_key = 'TPL-C' AND t.cycle_no = ?
                """, String.class, Long.valueOf(courseId), cycleNo);
    }

    private void assertDue(String courseId, String templateKey, String expected) {
        String actual = jdbc.queryForObject("""
                SELECT t.due_date::text FROM tasks t
                  JOIN task_templates tt ON tt.id = t.template_id
                 WHERE t.course_id = ? AND tt.template_key = ?
                """, String.class, Long.valueOf(courseId), templateKey);
        assertThat(actual).isEqualTo(expected);
    }
}