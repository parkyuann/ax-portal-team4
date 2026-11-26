package com.axportal.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/**
 * IMP01~IMP04 과정 CSV 가져오기.
 *
 * 픽스처의 사업은 '테스트 사업', 조직은 '테스트 조직 1·2', 영역 code는 TAREA1·TAREA2다.
 * 담당자로 쓸 수 있는 활성 사용자는 t-active(조직 1 소속)와 t-lead1이고, t-pending*은
 * 대기 상태라 담당자가 될 수 없다.
 *
 * 테스트가 한 트랜잭션 안에서 돌아 JPA 1차 캐시가 남는다. jdbc로 고친 뒤 서비스가 그
 * 행을 다시 읽어야 하면 reload()로 비운다. 실제 요청은 요청마다 컨텍스트가 새로 생긴다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class ImportTest {

    private static final String BIZ = "테스트 사업";
    private static final String ORG1 = "테스트 조직 1";
    private static final String HEADER = "external_key,business,name,start_date,end_date,"
            + "capacity,length_type,org_unit,assignee_TAREA1,assignee_TAREA2";
    private static final String NO_ASSIGNEE_HEADER = "external_key,business,name,start_date,end_date,"
            + "capacity,length_type,org_unit";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;

    // ---- 도우미 ----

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

    private MockHttpSession loginAsSecondAdmin() throws Exception {
        jdbc.update("""
                INSERT INTO users (name, email, provider, provider_id, status)
                VALUES ('두번째관리자', 't-admin2@example.com', 'TEST', 't-admin2@example.com', 'ACTIVE')
                """);
        jdbc.update("""
                INSERT INTO user_roles (user_id, role, scope_type)
                VALUES ((SELECT id FROM users WHERE email = 't-admin2@example.com'), 'ADMIN', 'GLOBAL')
                """);
        return login("t-admin2@example.com", "두번째관리자");
    }

    private static String raw(String... cells) {
        return String.join(",", cells);
    }

    private static String line(String key, String business, String name, String org,
                               String area1, String area2) {
        return raw(key, business, name, "2026-03-02", "2026-06-30", "30", "단기", org, area1, area2);
    }

    private static String csv(String... rows) {
        return HEADER + "\n" + String.join("\n", rows) + "\n";
    }

    private static String csvWithHeader(String header, String... rows) {
        return header + "\n" + String.join("\n", rows) + "\n";
    }

    private void insertCourse(String key, String name) {
        jdbc.update("""
                INSERT INTO courses (business_id, external_key, name, start_date, end_date,
                                     capacity, length_type, org_unit_id)
                VALUES ((SELECT id FROM businesses WHERE code = 'TBIZ'), ?, ?,
                        DATE '2026-03-02', DATE '2026-06-30', 30, 'SHORT',
                        (SELECT id FROM org_units WHERE code = 'TORG1'))
                """, key, name);
    }

    /** 다른 사업과 그 사업의 조직을 넣는다. 외부 키가 시스템 전체에서 고유한지 보기 위해서다. */
    private void insertOtherBusiness() {
        jdbc.update("""
                INSERT INTO businesses (code, name, display_order, active)
                VALUES ('OBIZ', '다른 사업', 9, true)
                """);
        jdbc.update("""
                INSERT INTO org_units (business_id, code, name, display_order, active, is_public)
                VALUES ((SELECT id FROM businesses WHERE code = 'OBIZ'),
                        'OORG', '다른 조직', 9, true, false)
                """);
    }

    private void assign(String courseKey, String areaCode, String email) {
        jdbc.update("""
                INSERT INTO course_assignees (course_id, area_id, user_id)
                VALUES ((SELECT id FROM courses WHERE external_key = ?),
                        (SELECT id FROM areas WHERE code = ?),
                        (SELECT id FROM users WHERE email = ?))
                """, courseKey, areaCode, email);
    }

    /** 종료일 기준(END) 할 일 하나. 마감은 과정 종료일 2026-06-30이다. */
    private void insertEndTask(Long courseId, String title, boolean done) {
        jdbc.update("""
                INSERT INTO tasks
                    (business_id, course_id, area_id, title, needs_review, cycle_no,
                     base_date, offset_days, raw_date, due_date, shift_reasons, status, base_type)
                VALUES ((SELECT id FROM businesses WHERE code = 'TBIZ'), ?,
                        (SELECT id FROM areas WHERE code = 'TAREA1'), ?, false, 0,
                        DATE '2026-06-30', 0, DATE '2026-06-30', DATE '2026-06-30',
                        '{}'::text[], 'TODO', 'END')
                """, courseId, title);
        if (done) {
            jdbc.update("""
                    UPDATE tasks SET status = 'DONE', completed_by = ?, completed_at = now()
                     WHERE course_id = ? AND title = ?
                    """, userId("t-active@example.com"), courseId, title);
        }
    }

    private String dueOf(Long courseId, String title) {
        return jdbc.queryForObject(
                "SELECT due_date::text FROM tasks WHERE course_id = ? AND title = ?",
                String.class, courseId, title);
    }

    private String changeOf(Long courseId, String key) {
        return jdbc.queryForObject("""
                SELECT changes ->> ? FROM audit_logs
                 WHERE action = 'COURSE_UPDATE' AND target_type = 'COURSE' AND target_id = ?
                """, String.class, key, String.valueOf(courseId));
    }

    private Long userId(String email) {
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }

    private ResultActions upload(MockHttpSession session, byte[] content, String fileName,
                                 String dryRun) throws Exception {
        var request = multipart("/api/admin/courses/import")
                .file(new MockMultipartFile("file", fileName, "text/csv", content));
        if (dryRun != null) {
            request.param("dryRun", dryRun);
        }
        if (session != null) {
            request.session(session);
        }
        request.with(csrf());
        return mockMvc.perform(request);
    }

    private String text(ResultActions actions) throws Exception {
        return actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String previewOk(String csv) throws Exception {
        return text(upload(loginAsAdmin(), csv.getBytes(StandardCharsets.UTF_8), "courses.csv", "true")
                .andExpect(status().isCreated()));
    }

    private String jobId(String body) {
        return JsonPath.read(body, "$.id");
    }

    private String revision(String body) {
        return JsonPath.read(body, "$.previewRevision");
    }

    private ResultActions detail(MockHttpSession session, String jobId, String query) throws Exception {
        return mockMvc.perform(get("/api/admin/imports/{id}" + query, jobId).session(session));
    }

    private ResultActions apply(MockHttpSession session, String jobId, String key,
                                boolean skipErrorRows, String revision) throws Exception {
        var request = post("/api/admin/imports/{id}/apply", jobId)
                .session(session).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"skipErrorRows":%s,"previewRevision":"%s"}""".formatted(skipErrorRows, revision));
        if (key != null) {
            request.header("Idempotency-Key", key);
        }
        return mockMvc.perform(request);
    }

    private ResultActions cancel(MockHttpSession session, String jobId) throws Exception {
        return mockMvc.perform(post("/api/admin/imports/{id}/cancel", jobId)
                .session(session).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{}"));
    }

    // ---- IMP01 미리보기 ----

    @Test
    @DisplayName("미리보기는 추가·변경·그대로·오류·누락을 가르고 데이터는 바꾸지 않는다")
    void 미리보기는_행을_가르고_데이터를_바꾸지_않는다() throws Exception {
        insertCourse("EX-SAME", "그대로 과정");
        insertCourse("EX-CHANGE", "옛 이름");
        insertCourse("EX-MISSING", "누락 과정");

        String body = previewOk(csv(
                line("NEW-1", BIZ, "새 과정", ORG1, "t-active@example.com", ""),
                line("EX-SAME", BIZ, "그대로 과정", ORG1, "", ""),
                line("EX-CHANGE", BIZ, "바뀐 이름", ORG1, "", ""),
                line("BAD-1", "없는 사업", "x", ORG1, "", "")));

        assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("PREVIEW");
        assertThat((String) JsonPath.read(body, "$.kind")).isEqualTo("COURSES");
        assertThat((Integer) JsonPath.read(body, "$.counts.added")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(body, "$.counts.changed")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(body, "$.counts.unchanged")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(body, "$.counts.error")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(body, "$.counts.warning")).isEqualTo(0);
        assertThat((Integer) JsonPath.read(body, "$.missingCoursesCount")).isEqualTo(1);

        assertThat(count("SELECT count(*) FROM courses WHERE external_key = 'NEW-1'")).isZero();
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'IMPORT_APPLY'")).isZero();
    }

    @Test
    @DisplayName("행 조회는 번호 순이고 누락은 rowStatus=MISSING으로 따로 읽는다")
    void 행_조회는_번호_순이고_누락은_따로_읽는다() throws Exception {
        insertCourse("EX-SAME", "그대로 과정");
        insertCourse("EX-CHANGE", "옛 이름");
        insertCourse("EX-MISSING", "누락 과정");
        String body = previewOk(csv(
                line("NEW-1", BIZ, "새 과정", ORG1, "", ""),
                line("EX-CHANGE", BIZ, "바뀐 이름", ORG1, "", ""),
                line("EX-SAME", BIZ, "그대로 과정", ORG1, "", ""),
                line("BAD-1", "없는 사업", "x", ORG1, "", "")));
        MockHttpSession admin = loginAsAdmin();

        detail(admin, jobId(body), "?size=100")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.job.id").value(jobId(body)))
                .andExpect(jsonPath("$.rows.items.length()").value(4))
                .andExpect(jsonPath("$.rows.items[0].rowNumber").value(2))
                .andExpect(jsonPath("$.rows.items[0].status").value("ADD"))
                .andExpect(jsonPath("$.rows.items[1].status").value("CHANGE"))
                .andExpect(jsonPath("$.rows.items[1].changes[0].field").value("name"))
                .andExpect(jsonPath("$.rows.items[1].changes[0].before").value("옛 이름"))
                .andExpect(jsonPath("$.rows.items[1].changes[0].after").value("바뀐 이름"))
                .andExpect(jsonPath("$.rows.items[2].status").value("UNCHANGED"))
                .andExpect(jsonPath("$.rows.items[3].status").value("ERROR"))
                .andExpect(jsonPath("$.rows.items[3].errors[0].field").value("business"))
                .andExpect(jsonPath("$.rows.items[3].errors[0].code").value("NOT_FOUND"));

        detail(admin, jobId(body), "?rowStatus=MISSING")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.items.length()").value(1))
                .andExpect(jsonPath("$.rows.items[0].status").value("MISSING"))
                .andExpect(jsonPath("$.rows.items[0].key").value("EX-MISSING"))
                .andExpect(jsonPath("$.rows.items[0].rowNumber").isEmpty());

        detail(admin, jobId(body), "?page=2&size=2")
                .andExpect(jsonPath("$.rows.items.length()").value(2))
                .andExpect(jsonPath("$.rows.items[0].status").value("UNCHANGED"))
                .andExpect(jsonPath("$.rows.totalElements").value(4))
                .andExpect(jsonPath("$.rows.totalPages").value(2));
    }

    @Test
    @DisplayName("담당자를 찾지 못하면 오류가 아니라 경고이고 그 사람만 빠진다")
    void 담당자를_찾지_못하면_경고다() throws Exception {
        String body = previewOk(csv(line("NEW-1", BIZ, "새 과정", ORG1,
                "t-active@example.com;t-pending1@example.com", "nobody@example.com")));

        assertThat((Integer) JsonPath.read(body, "$.counts.added")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(body, "$.counts.error")).isZero();
        assertThat((Integer) JsonPath.read(body, "$.counts.warning")).isEqualTo(1);

        String rows = text(detail(loginAsAdmin(), jobId(body), "")
                .andExpect(jsonPath("$.rows.items[0].status").value("ADD"))
                .andExpect(jsonPath("$.rows.items[0].warnings.length()").value(2))
                .andExpect(jsonPath("$.rows.items[0].warnings[0].code").value("ASSIGNEE_NOT_FOUND")));
        Object assigned = JsonPath.read(rows,
                "$.rows.items[0].changes[?(@.field=='assignees')].after[0].userIds");
        assertThat(assigned.toString()).contains("\"" + userId("t-active@example.com") + "\"");
        assertThat(assigned.toString()).doesNotContain("\"" + userId("t-pending1@example.com") + "\"");
    }

    @Test
    @DisplayName("행 오류: 파일 내 중복 키, 날짜·정원·유형 형식, 없는 조직, 보관된 과정")
    void 행_오류의_사유를_알려_준다() throws Exception {
        insertCourse("ARCH", "보관된 과정");
        jdbc.update("""
                UPDATE courses SET archived_at = now(),
                       archived_by = (SELECT id FROM users WHERE email = 't-admin@example.com')
                 WHERE external_key = 'ARCH'
                """);

        String body = previewOk(csv(
                line("DUP", BIZ, "이름", ORG1, "", ""),
                line("DUP", BIZ, "이름", ORG1, "", ""),
                raw("D-DATE", BIZ, "이름", "2026-02-30", "2026-06-30", "30", "단기", ORG1, "", ""),
                raw("D-CAP", BIZ, "이름", "2026-03-02", "2026-06-30", "abc", "단기", ORG1, "", ""),
                line("D-ORG", BIZ, "이름", "없는 조직", "", ""),
                line("ARCH", BIZ, "이름", ORG1, "", "")));

        assertThat((Integer) JsonPath.read(body, "$.counts.error")).isEqualTo(6);
        assertThat((Integer) JsonPath.read(body, "$.counts.added")).isZero();

        detail(loginAsAdmin(), jobId(body), "?size=100")
                .andExpect(jsonPath("$.rows.items[0].errors[0].code").value("DUPLICATE"))
                .andExpect(jsonPath("$.rows.items[1].errors[0].code").value("DUPLICATE"))
                .andExpect(jsonPath("$.rows.items[2].errors[0].field").value("start_date"))
                .andExpect(jsonPath("$.rows.items[3].errors[0].field").value("capacity"))
                .andExpect(jsonPath("$.rows.items[4].errors[0].field").value("org_unit"))
                .andExpect(jsonPath("$.rows.items[4].errors[0].code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.rows.items[5].errors[0].code").value("ARCHIVED_COURSE"));
    }

    @Test
    @DisplayName("다른 사업이 쓰는 외부 키는 행 오류다")
    void 다른_사업의_외부_키는_행_오류다() throws Exception {
        insertOtherBusiness();
        jdbc.update("""
                INSERT INTO courses (business_id, external_key, name, start_date, end_date,
                                     capacity, length_type, org_unit_id)
                VALUES ((SELECT id FROM businesses WHERE code = 'OBIZ'), 'X-OTHER', '다른 사업 과정',
                        DATE '2026-03-02', DATE '2026-06-30', 30, 'SHORT',
                        (SELECT id FROM org_units WHERE code = 'OORG'))
                """);

        String body = previewOk(csv(line("X-OTHER", BIZ, "이름", ORG1, "", "")));

        assertThat((Integer) JsonPath.read(body, "$.counts.error")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(body, "$.counts.added")).isZero();

        detail(loginAsAdmin(), jobId(body), "?size=100")
                .andExpect(jsonPath("$.rows.items[0].errors[0].code").value("KEY_IN_USE"));
    }

    @Test
    @DisplayName("사업이 달라도 파일 안에서 같은 외부 키는 중복이다")
    void 사업이_달라도_파일_안_같은_키는_중복이다() throws Exception {
        insertOtherBusiness();

        String body = previewOk(csv(
                line("DUPX", BIZ, "이름", ORG1, "", ""),
                line("DUPX", "다른 사업", "이름", "다른 조직", "", "")));

        assertThat((Integer) JsonPath.read(body, "$.counts.error")).isEqualTo(2);
        assertThat((Integer) JsonPath.read(body, "$.counts.added")).isZero();

        detail(loginAsAdmin(), jobId(body), "?size=100")
                .andExpect(jsonPath("$.rows.items[0].errors[0].code").value("DUPLICATE"));
    }

    @Test
    @DisplayName("파일 오류는 422이고 dryRun이 true가 아니면 400이다")
    void 파일_오류는_422이고_dryRun이_아니면_400이다() throws Exception {
        MockHttpSession admin = loginAsAdmin();
        byte[] ok = csv(line("NEW-1", BIZ, "새 과정", ORG1, "", "")).getBytes(StandardCharsets.UTF_8);

        upload(admin, new byte[0], "courses.csv", "true")
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
        upload(admin, ok, "courses.txt", "true").andExpect(status().is(422));
        upload(admin, "external_key,name\nA,B\n".getBytes(StandardCharsets.UTF_8),
                "courses.csv", "true").andExpect(status().is(422));
        upload(admin, csv(line("NEW-1", BIZ, "새 과정", ORG1, "", ""))
                .replace("새 과정", "한글이름").getBytes(Charset.forName("EUC-KR")),
                "courses.csv", "true").andExpect(status().is(422));
        upload(admin, "a,b\n\"1,2\n".getBytes(StandardCharsets.UTF_8), "courses.csv", "true")
                .andExpect(status().is(422));

        upload(admin, ok, "courses.csv", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
        upload(admin, ok, "courses.csv", "false").andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("로그인이 없으면 401, 관리자가 아니면 403, CSRF가 없으면 403이다")
    void 권한을_검사한다() throws Exception {
        byte[] ok = csv(line("NEW-1", BIZ, "새 과정", ORG1, "", "")).getBytes(StandardCharsets.UTF_8);

        upload(null, ok, "courses.csv", "true").andExpect(status().isUnauthorized());
        upload(login("t-lead1@example.com", "테스트리더1"), ok, "courses.csv", "true")
                .andExpect(status().isForbidden());

        mockMvc.perform(multipart("/api/admin/courses/import")
                        .file(new MockMultipartFile("file", "courses.csv", "text/csv", ok))
                        .param("dryRun", "true")
                        .session(loginAsAdmin()))
                .andExpect(status().isForbidden());
    }

    // ---- IMP02 조회 ----

    @Test
    @DisplayName("조회: 남의 작업과 없는 작업은 404, 경로·조건 형식이 틀리면 400이다")
    void 조회의_오류를_가른다() throws Exception {
        String body = previewOk(csv(line("NEW-1", BIZ, "새 과정", ORG1, "", "")));
        String id = jobId(body);

        detail(loginAsSecondAdmin(), id, "").andExpect(status().isNotFound());

        MockHttpSession admin = loginAsAdmin();
        detail(admin, "999999", "").andExpect(status().isNotFound());
        detail(admin, "abc", "").andExpect(status().isBadRequest());
        detail(admin, id, "?size=101").andExpect(status().isBadRequest());
        detail(admin, id, "?page=0").andExpect(status().isBadRequest());
        detail(admin, id, "?rowStatus=ZZZ").andExpect(status().isBadRequest());
    }

    // ---- IMP03 적용 ----

    @Test
    @DisplayName("적용하면 과정이 만들어지고 고쳐지며 가져온 시각과 감사 기록이 남는다")
    void 적용하면_과정을_만들고_고친다() throws Exception {
        insertCourse("EX-CHANGE", "옛 이름");
        insertCourse("EX-MISSING", "누락 과정");
        String body = previewOk(csv(
                line("NEW-1", BIZ, "새 과정", ORG1, "t-active@example.com", ""),
                line("EX-CHANGE", BIZ, "바뀐 이름", ORG1, "", "")));

        apply(loginAsAdmin(), jobId(body), "key-1", false, revision(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPLIED"))
                .andExpect(jsonPath("$.appliedAt").isNotEmpty());
        reload();

        assertThat(count("SELECT count(*) FROM courses WHERE external_key = 'NEW-1'")).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT name FROM courses WHERE external_key = 'EX-CHANGE'", String.class))
                .isEqualTo("바뀐 이름");
        assertThat(count("SELECT count(*) FROM courses WHERE external_key IN ('NEW-1','EX-CHANGE') "
                + "AND last_imported_at IS NOT NULL")).isEqualTo(2);
        // 파일에 없는 과정은 건드리지 않는다
        assertThat(jdbc.queryForObject(
                "SELECT name FROM courses WHERE external_key = 'EX-MISSING'", String.class))
                .isEqualTo("누락 과정");
        assertThat(count("SELECT count(*) FROM courses WHERE external_key = 'EX-MISSING' "
                + "AND last_imported_at IS NULL")).isEqualTo(1);

        assertThat(count("SELECT count(*) FROM course_assignees ca JOIN courses c ON c.id = ca.course_id "
                + "WHERE c.external_key = 'NEW-1' AND ca.user_id = ?", userId("t-active@example.com")))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'IMPORT_APPLY'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'COURSE_CREATE'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'COURSE_UPDATE'")).isEqualTo(1);
    }

    @Test
    @DisplayName("담당자가 달라진 과정은 배정을 통째로 바꾼다")
    void 담당자가_달라지면_배정을_바꾼다() throws Exception {
        insertCourse("EX-CHANGE", "그대로 이름");
        jdbc.update("""
                INSERT INTO course_assignees (course_id, area_id, user_id)
                VALUES ((SELECT id FROM courses WHERE external_key = 'EX-CHANGE'),
                        (SELECT id FROM areas WHERE code = 'TAREA1'),
                        (SELECT id FROM users WHERE email = 't-active@example.com'))
                """);
        String body = previewOk(csv(
                line("EX-CHANGE", BIZ, "그대로 이름", ORG1, "t-lead1@example.com", "")));
        assertThat((Integer) JsonPath.read(body, "$.counts.changed")).isEqualTo(1);

        apply(loginAsAdmin(), jobId(body), "key-1", false, revision(body)).andExpect(status().isOk());
        reload();

        assertThat(count("SELECT count(*) FROM course_assignees")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM course_assignees WHERE user_id = ?",
                userId("t-lead1@example.com"))).isEqualTo(1);
    }

    @Test
    @DisplayName("오류 행이 있으면 skipErrorRows 값과 관계없이 적용하지 않는다 (질의응답 27번)")
    void 오류_행이_있으면_건너뛰기와_상관없이_적용되지_않는다() throws Exception {
        String body = previewOk(csv(
                line("NEW-1", BIZ, "새 과정", ORG1, "", ""),
                line("BAD-1", "없는 사업", "x", ORG1, "", "")));
        MockHttpSession admin = loginAsAdmin();

        apply(admin, jobId(body), "key-1", false, revision(body))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
        apply(admin, jobId(body), "key-2", true, revision(body))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));

        reload();
        assertThat(count("SELECT count(*) FROM courses WHERE external_key IN ('NEW-1','BAD-1')")).isZero();
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'IMPORT_APPLY'")).isZero();
    }

    @Test
    @DisplayName("파일에 담당자 열이 없으면 기존 배정을 유지한다")
    void 담당자_열이_없으면_기존_배정을_유지한다() throws Exception {
        insertCourse("EX-KEEP", "옛 이름");
        assign("EX-KEEP", "TAREA1", "t-active@example.com");
        assign("EX-KEEP", "TAREA2", "t-lead1@example.com");

        String same = previewOk(csvWithHeader(NO_ASSIGNEE_HEADER,
                raw("EX-KEEP", BIZ, "옛 이름", "2026-03-02", "2026-06-30", "30", "단기", ORG1)));
        assertThat((Integer) JsonPath.read(same, "$.counts.changed")).isZero();

        String renamed = previewOk(csvWithHeader(NO_ASSIGNEE_HEADER,
                raw("EX-KEEP", BIZ, "바뀐 이름", "2026-03-02", "2026-06-30", "30", "단기", ORG1)));
        assertThat((Integer) JsonPath.read(renamed, "$.counts.changed")).isEqualTo(1);
        apply(loginAsAdmin(), jobId(renamed), "key-1", false, revision(renamed))
                .andExpect(status().isOk());
        reload();

        assertThat(jdbc.queryForObject(
                "SELECT name FROM courses WHERE external_key = 'EX-KEEP'", String.class))
                .isEqualTo("바뀐 이름");
        assertThat(count("SELECT count(*) FROM course_assignees")).isEqualTo(2);
    }

    @Test
    @DisplayName("헤더에 열이 있는 영역만 교체하고 나머지 영역의 배정은 유지한다")
    void 헤더에_있는_영역만_교체한다() throws Exception {
        insertCourse("EX-KEEP", "그대로 이름");
        assign("EX-KEEP", "TAREA1", "t-active@example.com");
        assign("EX-KEEP", "TAREA2", "t-lead1@example.com");

        String body = previewOk(csvWithHeader(NO_ASSIGNEE_HEADER + ",assignee_TAREA1",
                raw("EX-KEEP", BIZ, "그대로 이름", "2026-03-02", "2026-06-30", "30", "단기", ORG1,
                        "t-lead1@example.com")));
        assertThat((Integer) JsonPath.read(body, "$.counts.changed")).isEqualTo(1);
        apply(loginAsAdmin(), jobId(body), "key-1", false, revision(body)).andExpect(status().isOk());
        reload();

        String byArea = "SELECT count(*) FROM course_assignees ca JOIN areas a ON a.id = ca.area_id "
                + "WHERE a.code = ? AND ca.user_id = ?";
        assertThat(count(byArea, "TAREA1", userId("t-lead1@example.com"))).isEqualTo(1);
        assertThat(count(byArea, "TAREA2", userId("t-lead1@example.com"))).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM course_assignees WHERE user_id = ?",
                userId("t-active@example.com"))).isZero();
    }

    @Test
    @DisplayName("종료일이 바뀌면 미완료 할 일의 마감만 다시 잡고 완료 건은 그대로 두며 변경 이력을 남긴다")
    void 일정이_바뀌면_미완료만_다시_계산한다() throws Exception {
        insertCourse("EX-CHANGE", "그대로 이름");
        Long course = jdbc.queryForObject(
                "SELECT id FROM courses WHERE external_key = 'EX-CHANGE'", Long.class);
        insertEndTask(course, "미완료 마감 업무", false);
        insertEndTask(course, "완료 마감 업무", true);

        String body = previewOk(csv(
                raw("EX-CHANGE", BIZ, "그대로 이름", "2026-03-02", "2026-07-15", "30", "단기", ORG1,
                        "", "")));
        assertThat((Integer) JsonPath.read(body, "$.counts.changed")).isEqualTo(1);
        apply(loginAsAdmin(), jobId(body), "key-1", false, revision(body)).andExpect(status().isOk());
        reload();

        assertThat(dueOf(course, "미완료 마감 업무")).isEqualTo("2026-07-15");
        assertThat(dueOf(course, "완료 마감 업무")).isEqualTo("2026-06-30");
        assertThat(changeOf(course, "endDateBefore")).isEqualTo("2026-06-30");
        assertThat(changeOf(course, "endDateAfter")).isEqualTo("2026-07-15");
        assertThat(changeOf(course, "recalculated")).isEqualTo("1");
        assertThat(changeOf(course, "preservedCompleted")).isEqualTo("1");
    }

    @Test
    @DisplayName("length_type 열이 없어도 미리보기된다")
    void 구분_열이_없어도_미리보기된다() throws Exception {
        String body = previewOk(csvWithHeader(
                "external_key,business,name,start_date,end_date,capacity,org_unit",
                raw("NEW-1", BIZ, "새 과정", "2026-03-02", "2026-06-30", "30", ORG1)));

        assertThat((Integer) JsonPath.read(body, "$.counts.error")).isZero();
        assertThat((Integer) JsonPath.read(body, "$.counts.added")).isEqualTo(1);
    }

    @Test
    @DisplayName("length_type 열 값은 기간과 달라도 오류가 아니고 변경으로도 보지 않는다")
    void 구분_열_값은_무시한다() throws Exception {
        insertCourse("EX-A", "이름A");
        insertCourse("EX-B", "이름B");

        String body = previewOk(csvWithHeader(
                "external_key,business,name,start_date,end_date,capacity,length_type,org_unit",
                raw("EX-A", BIZ, "이름A", "2026-03-02", "2026-06-30", "30", "장기", ORG1),
                raw("EX-B", BIZ, "이름B", "2026-03-02", "2026-06-30", "30", "중기", ORG1)));

        assertThat((Integer) JsonPath.read(body, "$.counts.error")).isZero();
        assertThat((Integer) JsonPath.read(body, "$.counts.changed")).isZero();
        assertThat((Integer) JsonPath.read(body, "$.counts.unchanged")).isEqualTo(2);
    }

    @Test
    @DisplayName("기간이 바뀌면 파일의 length_type 값과 관계없이 구분이 다시 정해진다")
    void 기간이_바뀌면_구분이_다시_정해진다() throws Exception {
        insertCourse("EX-LEN", "같은 이름");

        String body = previewOk(csvWithHeader(
                "external_key,business,name,start_date,end_date,capacity,length_type,org_unit",
                raw("EX-LEN", BIZ, "같은 이름", "2026-03-02", "2026-12-31", "30", "단기", ORG1)));
        assertThat((Integer) JsonPath.read(body, "$.counts.changed")).isEqualTo(1);

        apply(loginAsAdmin(), jobId(body), "key-1", false, revision(body)).andExpect(status().isOk());
        reload();

        assertThat(jdbc.queryForObject(
                "SELECT length_type FROM courses WHERE external_key = 'EX-LEN'", String.class))
                .isEqualTo("LONG");
    }

    @Test
    @DisplayName("미리보기 뒤에 데이터가 바뀌었거나 revision이 다르면 PREVIEW_STALE 409다")
    void 미리보기_뒤에_바뀌면_409다() throws Exception {
        String body = previewOk(csv(line("NEW-1", BIZ, "새 과정", ORG1, "", "")));
        MockHttpSession admin = loginAsAdmin();

        apply(admin, jobId(body), "key-1", false, "다른-revision")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PREVIEW_STALE"));

        // 미리보기 뒤에 같은 외부 키의 과정이 먼저 들어왔다
        insertCourse("NEW-1", "끼어든 과정");
        apply(admin, jobId(body), "key-2", false, revision(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PREVIEW_STALE"));
        assertThat(jdbc.queryForObject(
                "SELECT name FROM courses WHERE external_key = 'NEW-1'", String.class))
                .isEqualTo("끼어든 과정");
    }

    @Test
    @DisplayName("같은 키·본문은 처음 응답을 돌려주고, 다른 본문은 409, 키가 없으면 422다")
    void 적용은_멱등이다() throws Exception {
        String body = previewOk(csv(line("NEW-1", BIZ, "새 과정", ORG1, "", "")));
        MockHttpSession admin = loginAsAdmin();
        String id = jobId(body);

        apply(admin, id, "key-1", false, revision(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPLIED"));
        apply(admin, id, "key-1", false, revision(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.status").value("APPLIED"));
        assertThat(count("SELECT count(*) FROM courses WHERE external_key = 'NEW-1'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'IMPORT_APPLY'")).isEqualTo(1);

        apply(admin, id, "key-1", true, revision(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("IDEMPOTENCY_KEY_REUSED"));

        // 이미 적용된 작업은 새 키로 와도 기존 결과를 준다
        apply(admin, id, "key-2", false, revision(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPLIED"));
        assertThat(count("SELECT count(*) FROM courses WHERE external_key = 'NEW-1'")).isEqualTo(1);

        apply(admin, id, null, false, revision(body))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("프론트처럼 작업 ID를 키로 쓰면, 실패한 적용 뒤 같은 키로 다시 적용할 수 있다")
    void 실패한_적용은_같은_키로_다시_시도할_수_있다() throws Exception {
        MockHttpSession admin = loginAsAdmin();

        String withError = previewOk(csv(
                line("NEW-1", BIZ, "새 과정", ORG1, "", ""),
                line("BAD-1", "없는 사업", "x", ORG1, "", "")));
        String id = jobId(withError);
        // 오류 행이 있으면 skipErrorRows와 상관없이 막힌다. 실패한 키는 풀려 있어서
        // 같은 키·다른 본문도 409가 아니라 같은 오류를 다시 받는다
        apply(admin, id, id, false, revision(withError)).andExpect(status().is(422));
        apply(admin, id, id, true, revision(withError)).andExpect(status().is(422));

        String stale = previewOk(csv(line("NEW-2", BIZ, "새 과정", ORG1, "", "")));
        String staleId = jobId(stale);
        apply(admin, staleId, staleId, false, "다른-revision").andExpect(status().isConflict());
        apply(admin, staleId, staleId, false, revision(stale))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPLIED"));
    }

    @Test
    @DisplayName("10MB를 넘는 파일과 10,000행을 넘는 파일은 422다")
    void 크기와_행_수_제한을_검사한다() throws Exception {
        MockHttpSession admin = loginAsAdmin();

        byte[] big = new byte[10 * 1024 * 1024 + 1];
        java.util.Arrays.fill(big, (byte) 'a');
        upload(admin, big, "courses.csv", "true").andExpect(status().is(422));

        StringBuilder rows = new StringBuilder(HEADER).append("\n");
        for (int i = 0; i < 10_001; i++) {
            rows.append(line("K-" + i, BIZ, "이름", ORG1, "", "")).append("\n");
        }
        upload(admin, rows.toString().getBytes(StandardCharsets.UTF_8), "courses.csv", "true")
                .andExpect(status().is(422));
    }

    // ---- IMP04 취소와 만료 ----

    @Test
    @DisplayName("취소는 되풀이해도 같은 결과이고, 취소한 작업은 적용할 수 없으며, 적용된 작업은 취소할 수 없다")
    void 취소를_검사한다() throws Exception {
        MockHttpSession admin = loginAsAdmin();
        String cancelled = previewOk(csv(line("NEW-1", BIZ, "새 과정", ORG1, "", "")));

        cancel(admin, jobId(cancelled)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        cancel(admin, jobId(cancelled)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        apply(admin, jobId(cancelled), "key-1", false, revision(cancelled))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_IMPORT_STATE"));
        assertThat(count("SELECT count(*) FROM courses WHERE external_key = 'NEW-1'")).isZero();

        String applied = previewOk(csv(line("NEW-2", BIZ, "새 과정", ORG1, "", "")));
        apply(admin, jobId(applied), "key-2", false, revision(applied)).andExpect(status().isOk());
        cancel(admin, jobId(applied)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_IMPORT_STATE"));

        cancel(loginAsSecondAdmin(), jobId(cancelled)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("만료된 미리보기는 EXPIRED이고 적용·취소는 409다")
    void 만료된_미리보기는_적용할_수_없다() throws Exception {
        String body = previewOk(csv(line("NEW-1", BIZ, "새 과정", ORG1, "", "")));
        MockHttpSession admin = loginAsAdmin();
        jdbc.update("UPDATE import_jobs SET expires_at = now() - interval '1 minute'");
        reload();

        detail(admin, jobId(body), "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.job.status").value("EXPIRED"));
        apply(admin, jobId(body), "key-1", false, revision(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_IMPORT_STATE"));
        cancel(admin, jobId(body)).andExpect(status().isConflict());
        assertThat(count("SELECT count(*) FROM courses WHERE external_key = 'NEW-1'")).isZero();
    }
}
