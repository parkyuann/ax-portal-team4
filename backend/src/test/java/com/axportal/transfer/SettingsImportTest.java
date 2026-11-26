package com.axportal.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.axportal.holiday.Holiday;
import com.axportal.holiday.HolidayRepository;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/**
 * IMP06 설정 가져오기 중 settings(회사 휴무일). 적용은 IMP03을 같이 쓴다.
 *
 * 파일은 내보내기(IMP05)가 만드는 묶음 형식이다. 한 트랜잭션 안에서 도는 테스트라 jdbc로
 * 결과를 읽기 전에 reload()로 반영한다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class SettingsImportTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired HolidayRepository holidayRepository;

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

    private static String bundle(String kind, String... records) {
        return "{\"formatVersion\":1,\"kind\":\"" + kind
                + "\",\"exportedAt\":\"2026-11-24T00:00:00Z\",\"records\":["
                + String.join(",", records) + "]}";
    }

    private static String holiday(String date, String name) {
        return "{\"date\":\"" + date + "\",\"name\":\"" + name + "\",\"source\":\"MANUAL\"}";
    }

    @Test
    void 공통_설정과_수동_휴무일을_같은_파일에서_복원한다() throws Exception {
        jdbc.update("INSERT INTO settings (setting_key, setting_value) VALUES ('confidence_threshold', '0.6')");
        String body = previewOk(bundle("settings",
                """
                {"settingKey":"confidence_threshold","settingValue":"0.91"}
                """,
                holiday("2027-12-30", "복원 휴무일"),
                """
                {"settingKey":"ask_answer_threshold","settingValue":"0.92"}
                """));
        assertThat((Integer) JsonPath.read(body, "$.counts.added")).isEqualTo(2);
        assertThat((Integer) JsonPath.read(body, "$.counts.changed")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(body, "$.counts.error")).isZero();

        apply(loginAsAdmin(), jobId(body), "portable-settings-apply", false, revision(body), "[]")
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("""
                SELECT setting_value FROM settings WHERE setting_key = 'confidence_threshold'
                """, String.class)).isEqualTo("0.91");
        assertThat(jdbc.queryForObject("""
                SELECT version FROM settings WHERE setting_key = 'confidence_threshold'
                """, Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT setting_value FROM settings WHERE setting_key = 'ask_answer_threshold'
                """, String.class)).isEqualTo("0.92");
        assertThat(holidayName("2027-12-30")).isEqualTo("복원 휴무일");
    }

    @Test
    void 이전_대상이_아닌_설정과_중복_설정은_오류로_처리한다() throws Exception {
        String body = previewOk(bundle("settings",
                """
                {"settingKey":"alert_last_run_date","settingValue":"2026-11-25"}
                """,
                """
                {"settingKey":"due_soon_days","settingValue":"5"}
                """,
                """
                {"settingKey":"due_soon_days","settingValue":"3"}
                """,
                """
                {"settingKey":"ask_answer_threshold","settingValue":"1.01"}
                """));
        assertThat((Integer) JsonPath.read(body, "$.counts.error")).isEqualTo(4);
        apply(loginAsAdmin(), jobId(body), "portable-settings-reject", false, revision(body), "[]")
                .andExpect(status().is(422));
        assertThat(count("SELECT count(*) FROM settings WHERE setting_key = 'due_soon_days'")).isZero();
    }

    private void insertHoliday(String date, String name, Holiday.Source source) {
        holidayRepository.saveAndFlush(new Holiday(LocalDate.parse(date), name, source));
    }

    private int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }

    private String holidayName(String date) {
        return jdbc.queryForObject(
                "SELECT name FROM holidays WHERE holiday_date = DATE '" + date + "'", String.class);
    }

    private ResultActions upload(MockHttpSession session, String kind, String dryRun,
                                 String fileName, byte[] content) throws Exception {
        var request = multipart("/api/admin/import")
                .file(new MockMultipartFile("file", fileName, "application/json", content));
        if (kind != null) {
            request.param("kind", kind);
        }
        if (dryRun != null) {
            request.param("dryRun", dryRun);
        }
        if (session != null) {
            request.session(session);
        }
        request.with(csrf());
        return mockMvc.perform(request);
    }

    private ResultActions upload(String kind, String dryRun, String json) throws Exception {
        return upload(loginAsAdmin(), kind, dryRun, "settings.json",
                json.getBytes(StandardCharsets.UTF_8));
    }

    private String previewOk(String json) throws Exception {
        return upload("settings", "true", json).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private static String jobId(String body) {
        return JsonPath.read(body, "$.id");
    }

    private static String revision(String body) {
        return JsonPath.read(body, "$.previewRevision");
    }

    private ResultActions apply(MockHttpSession session, String jobId, String key,
                                boolean skipErrorRows, String revision, String keepKeys)
            throws Exception {
        var request = post("/api/admin/imports/{id}/apply", jobId)
                .session(session).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"skipErrorRows":%s,"previewRevision":"%s","keepKeys":%s}"""
                        .formatted(skipErrorRows, revision, keepKeys));
        if (key != null) {
            request.header("Idempotency-Key", key);
        }
        return mockMvc.perform(request);
    }

    // ---- IMP06 미리보기 ----

    @Test
    @DisplayName("휴일 미리보기는 추가·변경·그대로·오류를 가르고 데이터는 바꾸지 않는다")
    void 휴일_미리보기는_행을_가르고_데이터를_바꾸지_않는다() throws Exception {
        insertHoliday("2027-01-01", "새해", Holiday.Source.MANUAL);
        insertHoliday("2027-03-01", "옛 이름", Holiday.Source.MANUAL);
        insertHoliday("2027-05-05", "어린이날", Holiday.Source.API);

        String body = previewOk(bundle("settings",
                holiday("2027-12-25", "성탄절"),
                holiday("2027-01-01", "새해"),
                holiday("2027-03-01", "삼일절"),
                holiday("2027-05-05", "임시"),
                holiday("2027-02-30", "없는 날"),
                holiday("2027-07-01", "중복"),
                holiday("2027-07-01", "중복")));

        assertThat((String) JsonPath.read(body, "$.kind")).isEqualTo("SETTINGS");
        assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("PREVIEW");
        assertThat((Integer) JsonPath.read(body, "$.counts.added")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(body, "$.counts.changed")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(body, "$.counts.unchanged")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(body, "$.counts.error")).isEqualTo(4);
        assertThat((Integer) JsonPath.read(body, "$.missingCoursesCount")).isZero();

        mockMvc.perform(get("/api/admin/imports/{id}?size=100", jobId(body)).session(loginAsAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.items.length()").value(7))
                .andExpect(jsonPath("$.rows.items[0].rowNumber").value(2))
                .andExpect(jsonPath("$.rows.items[0].status").value("ADD"))
                .andExpect(jsonPath("$.rows.items[0].key").value("2027-12-25"))
                .andExpect(jsonPath("$.rows.items[1].status").value("UNCHANGED"))
                .andExpect(jsonPath("$.rows.items[2].status").value("CHANGE"))
                .andExpect(jsonPath("$.rows.items[2].changes[0].field").value("name"))
                .andExpect(jsonPath("$.rows.items[2].changes[0].before").value("옛 이름"))
                .andExpect(jsonPath("$.rows.items[2].changes[0].after").value("삼일절"))
                .andExpect(jsonPath("$.rows.items[3].errors[0].code").value("HOLIDAY_ALREADY_EXISTS"))
                .andExpect(jsonPath("$.rows.items[4].errors[0].code").value("INVALID"))
                .andExpect(jsonPath("$.rows.items[5].errors[0].code").value("DUPLICATE"))
                .andExpect(jsonPath("$.rows.items[6].errors[0].code").value("DUPLICATE"));

        reload();
        assertThat(count("SELECT count(*) FROM holidays WHERE holiday_date = DATE '2027-12-25'")).isZero();
        assertThat(holidayName("2027-03-01")).isEqualTo("옛 이름");
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'IMPORT_APPLY'")).isZero();
    }

    @Test
    @DisplayName("파일 오류는 422, dryRun이나 kind가 틀리면 400이다")
    void 파일_오류는_422이고_쿼리가_틀리면_400이다() throws Exception {
        MockHttpSession admin = loginAsAdmin();
        String ok = bundle("settings", holiday("2027-12-25", "성탄절"));
        byte[] okBytes = ok.getBytes(StandardCharsets.UTF_8);

        upload(admin, "settings", "true", "settings.json", new byte[0]).andExpect(status().is(422));
        upload(admin, "settings", "true", "settings.txt", okBytes).andExpect(status().is(422));
        upload(admin, "settings", "true", "settings.json", "{".getBytes(StandardCharsets.UTF_8))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
        upload("settings", "true", bundle("qa", holiday("2027-12-25", "성탄절")))
                .andExpect(status().is(422));
        upload("settings", "true", ok.replace("\"formatVersion\":1", "\"formatVersion\":2"))
                .andExpect(status().is(422));
        upload("settings", "true", ok.replace("{\"formatVersion\"", "{\"extra\":1,\"formatVersion\""))
                .andExpect(status().is(422));
        upload("settings", "true", bundle("settings")).andExpect(status().is(422));
        upload("settings", "true", bundle("settings", "1")).andExpect(status().is(422));

        upload(admin, "settings", null, "settings.json", okBytes)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
        upload(admin, "settings", "false", "settings.json", okBytes).andExpect(status().isBadRequest());
        upload(admin, null, "true", "settings.json", okBytes).andExpect(status().isBadRequest());
        upload(admin, "bogus", "true", "settings.json", okBytes).andExpect(status().isBadRequest());
        upload(admin, "courses", "true", "settings.json", okBytes).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("로그인이 없으면 401, 관리자가 아니면 403, CSRF가 없으면 403이다")
    void 권한을_검사한다() throws Exception {
        byte[] ok = bundle("settings", holiday("2027-12-25", "성탄절")).getBytes(StandardCharsets.UTF_8);

        upload(null, "settings", "true", "settings.json", ok).andExpect(status().isUnauthorized());
        upload(login("t-lead1@example.com", "테스트리더1"), "settings", "true", "settings.json", ok)
                .andExpect(status().isForbidden());

        mockMvc.perform(multipart("/api/admin/import")
                        .file(new MockMultipartFile("file", "settings.json", "application/json", ok))
                        .param("kind", "settings").param("dryRun", "true")
                        .session(loginAsAdmin()))
                .andExpect(status().isForbidden());
    }

    // ---- IMP03 적용 ----

    @Test
    @DisplayName("적용하면 휴무일을 추가하고 이름을 바꾸며 감사 기록이 남는다")
    void 적용하면_휴무일을_추가하고_이름을_바꾼다() throws Exception {
        insertHoliday("2027-03-01", "옛 이름", Holiday.Source.MANUAL);
        String body = previewOk(bundle("settings",
                holiday("2027-12-25", "성탄절"), holiday("2027-03-01", "삼일절")));
        MockHttpSession admin = loginAsAdmin();

        apply(admin, jobId(body), "key-1", false, revision(body), "[]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPLIED"))
                .andExpect(jsonPath("$.kind").value("SETTINGS"));
        reload();

        assertThat(count("SELECT count(*) FROM holidays WHERE holiday_date = DATE '2027-12-25' "
                + "AND source = 'MANUAL'")).isEqualTo(1);
        assertThat(holidayName("2027-12-25")).isEqualTo("성탄절");
        assertThat(holidayName("2027-03-01")).isEqualTo("삼일절");
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'HOLIDAY_CREATE'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'HOLIDAY_UPDATE'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'IMPORT_APPLY'")).isEqualTo(1);

        // 같은 키로 다시 보내면 처음 응답이고 다시 적용하지 않는다
        apply(admin, jobId(body), "key-1", false, revision(body), "[]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPLIED"));
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'HOLIDAY_CREATE'")).isEqualTo(1);
    }

    @Test
    @DisplayName("keepKeys로 고른 변경은 적용하지 않고 현재 값을 유지한다")
    void keepKeys로_고른_변경은_유지된다() throws Exception {
        insertHoliday("2027-03-01", "옛 이름 1", Holiday.Source.MANUAL);
        insertHoliday("2027-08-15", "옛 이름 2", Holiday.Source.MANUAL);
        String body = previewOk(bundle("settings",
                holiday("2027-03-01", "삼일절"), holiday("2027-08-15", "광복절")));

        apply(loginAsAdmin(), jobId(body), "key-1", false, revision(body), "[\"2027-03-01\"]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPLIED"));
        reload();

        assertThat(holidayName("2027-03-01")).isEqualTo("옛 이름 1");
        assertThat(holidayName("2027-08-15")).isEqualTo("광복절");
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'HOLIDAY_UPDATE'")).isEqualTo(1);
    }

    @Test
    @DisplayName("keepKeys가 변경 행이 아니거나 적용할 변경이 남지 않으면 422다")
    void keepKeys가_잘못되었거나_적용할_변경이_없으면_422다() throws Exception {
        insertHoliday("2027-01-01", "새해", Holiday.Source.MANUAL);
        insertHoliday("2027-03-01", "옛 이름", Holiday.Source.MANUAL);
        MockHttpSession admin = loginAsAdmin();

        String body = previewOk(bundle("settings",
                holiday("2027-01-01", "새해"), holiday("2027-03-01", "삼일절")));
        // 그대로인 행과 파일에 없는 키는 변경 행이 아니다
        apply(admin, jobId(body), "key-1", false, revision(body), "[\"2027-01-01\"]")
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
        apply(admin, jobId(body), "key-2", false, revision(body), "[\"2099-01-01\"]")
                .andExpect(status().is(422));
        // 변경 행을 전부 유지하면 적용할 것이 남지 않는다
        apply(admin, jobId(body), "key-3", false, revision(body), "[\"2027-03-01\"]")
                .andExpect(status().is(422));
        reload();
        assertThat(holidayName("2027-03-01")).isEqualTo("옛 이름");

        // 처음부터 바뀔 것이 없는 파일도 같다
        String same = previewOk(bundle("settings", holiday("2027-01-01", "새해")));
        apply(admin, jobId(same), "key-4", false, revision(same), "[]").andExpect(status().is(422));
    }

    @Test
    @DisplayName("프론트처럼 작업 ID를 키로 쓰면, 실패한 적용 뒤 같은 키로 다시 적용할 수 있다")
    void 실패한_적용은_같은_키로_다시_시도할_수_있다() throws Exception {
        insertHoliday("2027-03-01", "옛 이름", Holiday.Source.MANUAL);
        String body = previewOk(bundle("settings", holiday("2027-03-01", "삼일절")));
        String id = jobId(body);
        MockHttpSession admin = loginAsAdmin();

        apply(admin, id, id, false, revision(body), "[\"2099-01-01\"]").andExpect(status().is(422));
        apply(admin, id, id, false, revision(body), "[]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPLIED"));
        reload();
        assertThat(holidayName("2027-03-01")).isEqualTo("삼일절");
    }

    @Test
    @DisplayName("미리보기 뒤에 같은 날짜가 생기면 PREVIEW_STALE 409다")
    void 미리보기_뒤에_바뀌면_409다() throws Exception {
        String body = previewOk(bundle("settings", holiday("2027-12-25", "성탄절")));
        insertHoliday("2027-12-25", "끼어든 휴일", Holiday.Source.MANUAL);

        apply(loginAsAdmin(), jobId(body), "key-1", false, revision(body), "[]")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PREVIEW_STALE"));
        assertThat(holidayName("2027-12-25")).isEqualTo("끼어든 휴일");
    }

    @Test
    @DisplayName("오류 행이 있으면 skipErrorRows를 true로 보내도 적용되지 않는다")
    void 오류_행이_있으면_건너뛰기를_켜도_적용되지_않는다() throws Exception {
        String body = previewOk(bundle("settings",
                holiday("2027-12-25", "성탄절"), holiday("2027-02-30", "없는 날")));
        MockHttpSession admin = loginAsAdmin();

        // 운영 질의응답 27번: 오류를 모두 고쳐야 전체가 들어간다
        apply(admin, jobId(body), "key-1", false, revision(body), "[]").andExpect(status().is(422));
        apply(admin, jobId(body), "key-2", true, revision(body), "[]").andExpect(status().is(422));
        reload();
        assertThat(count("SELECT count(*) FROM holidays WHERE holiday_date = DATE '2027-12-25'")).isZero();
        assertThat(count("SELECT count(*) FROM audit_logs WHERE action = 'IMPORT_APPLY'")).isZero();
    }

    @Test
    @DisplayName("휴무일을 가져오면 그날 마감인 미완료 할 일이 직전 영업일로 당겨진다")
    void 휴무일을_가져오면_미완료_마감을_다시_계산한다() throws Exception {
        // 운영 질의응답 25번: 쉬는 날이 바뀌면 미완료 마감을 다시 잡는다. 가져오기도 같은 서비스를 쓴다
        java.sql.Date due = java.sql.Date.valueOf("2026-12-16"); // 수요일
        jdbc.update("""
                INSERT INTO courses (business_id, external_key, name, start_date, end_date,
                                     capacity, length_type, org_unit_id)
                VALUES ((SELECT id FROM businesses WHERE code = 'TBIZ'), 'C-1', '예시 과정 1',
                        DATE '2026-11-16', DATE '2027-01-16', 30, 'LONG',
                        (SELECT id FROM org_units WHERE code = 'TORG1'))
                """);
        Long task = jdbc.queryForObject("""
                INSERT INTO tasks (business_id, course_id, area_id, title, needs_review, cycle_no,
                                   base_date, offset_days, raw_date, due_date, shift_reasons, status, base_type)
                VALUES ((SELECT id FROM businesses WHERE code = 'TBIZ'),
                        (SELECT id FROM courses WHERE external_key = 'C-1'),
                        (SELECT id FROM areas WHERE code = 'TAREA1'),
                        '업무 1', false, 0, ?, 0, ?, ?, '{}', 'TODO', 'START')
                RETURNING id
                """, Long.class, due, due, due);

        String body = previewOk(bundle("settings", holiday("2026-12-16", "휴무일 1")));
        apply(loginAsAdmin(), jobId(body), "key-1", false, revision(body), "[]")
                .andExpect(status().isOk());
        reload();

        assertThat(jdbc.queryForObject("SELECT due_date FROM tasks WHERE id = ?", LocalDate.class, task))
                .isEqualTo(LocalDate.of(2026, 12, 15));
        assertThat(jdbc.queryForObject("SELECT shift_reasons::text FROM tasks WHERE id = ?",
                String.class, task)).isEqualTo("{COMPANY_HOLIDAY}");
        // 원래 날짜는 그대로 둔다. 휴무일을 지우면 되돌아갈 기준이다
        assertThat(jdbc.queryForObject("SELECT raw_date FROM tasks WHERE id = ?", LocalDate.class, task))
                .isEqualTo(LocalDate.of(2026, 12, 16));
    }

    @Test
    @DisplayName("과정 가져오기에 keepKeys를 보내면 422다")
    void 과정_가져오기는_keepKeys를_거부한다() throws Exception {
        String csv = "external_key,business,name,start_date,end_date,capacity,length_type,org_unit,"
                + "assignee_TAREA1,assignee_TAREA2\n"
                + "NEW-9,테스트 사업,새 과정,2026-03-02,2026-06-30,30,단기,테스트 조직 1,,\n";
        MockHttpSession admin = loginAsAdmin();
        MvcResult result = mockMvc.perform(multipart("/api/admin/courses/import")
                        .file(new MockMultipartFile("file", "courses.csv", "text/csv",
                                csv.getBytes(StandardCharsets.UTF_8)))
                        .param("dryRun", "true").session(admin).with(csrf()))
                .andExpect(status().isCreated())
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);

        apply(admin, jobId(body), "key-1", false, revision(body), "[\"NEW-9\"]")
                .andExpect(status().is(422));
        assertThat(count("SELECT count(*) FROM courses WHERE external_key = 'NEW-9'")).isZero();
    }
}
