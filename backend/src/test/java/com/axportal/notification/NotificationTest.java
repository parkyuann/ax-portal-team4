package com.axportal.notification;

import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * NTF01 알림함 조회, NTF02 읽음 처리, 그리고 알림이 만들어지는 두 시점(리더 확인, 과정 담당 배정).
 *
 * 픽스처의 계정: t-active 담당자, t-lead1 리더(조직 1), t-admin 관리자, t-pending1 승인 대기.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class NotificationTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;

    /** jdbc로 행을 고친 뒤 부른다. 1차 캐시에 남은 옛 엔티티를 비워 DB에서 다시 읽게 한다. */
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

    private MockHttpSession assignee() throws Exception {
        return login("t-active@example.com", "테스트활성1");
    }

    private MockHttpSession leader1() throws Exception {
        return login("t-lead1@example.com", "테스트리더1");
    }

    private MockHttpSession admin() throws Exception {
        return login("t-admin@example.com", "테스트관리자");
    }

    private Long idOf(String table, String code) {
        return jdbc.queryForObject("SELECT id FROM " + table + " WHERE code = ?", Long.class, code);
    }

    private Long userId(String email) {
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    /** businessCode가 null이면 사업 없는 알림이다. 읽음이면 만든 시각에 읽은 것으로 넣는다. */
    private Long insertNotification(String email, String businessCode, String kind, String title,
                                    String createdAt, boolean read) {
        return jdbc.queryForObject("""
                INSERT INTO notifications (user_id, business_id, kind, title, created_at, read_at)
                VALUES (?, ?, ?, ?, ?::timestamptz, ?::timestamptz)
                RETURNING id
                """, Long.class,
                userId(email), businessCode == null ? null : idOf("businesses", businessCode),
                kind, title, createdAt, read ? createdAt : null);
    }

    private long unreadCountOf(String email) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM notifications WHERE user_id = ? AND read_at IS NULL",
                Long.class, userId(email));
    }

    // =====================================================
    // NTF01 조회
    // =====================================================

    @Test
    @DisplayName("본인 알림만 최신순으로 보고 안 읽은 건수를 함께 받는다")
    void 본인_알림만_최신순으로_본다() throws Exception {
        insertNotification("t-active@example.com", "TBIZ", "ASSIGNED", "오래된 알림", "2026-11-20T09:00:00+09:00", false);
        insertNotification("t-active@example.com", "TBIZ", "APPROVED", "새 알림", "2026-11-21T09:00:00+09:00", false);
        insertNotification("t-lead1@example.com", "TBIZ", "APPROVED", "남의 알림", "2026-11-22T09:00:00+09:00", false);

        mockMvc.perform(get("/api/me/notifications").session(assignee()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].title").value("새 알림"))
                .andExpect(jsonPath("$.items[1].title").value("오래된 알림"))
                .andExpect(jsonPath("$.items[0].read").value(false))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.unreadCount").value(2));
    }

    @Test
    @DisplayName("안 읽은 것만 거르면 목록은 줄고 안 읽은 건수는 그대로다")
    void 안_읽은_것만_거른다() throws Exception {
        insertNotification("t-active@example.com", "TBIZ", "ASSIGNED", "읽은 알림", "2026-11-20T09:00:00+09:00", true);
        insertNotification("t-active@example.com", "TBIZ", "APPROVED", "안 읽은 알림", "2026-11-21T09:00:00+09:00", false);

        mockMvc.perform(get("/api/me/notifications").param("unreadOnly", "true").session(assignee()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].title").value("안 읽은 알림"))
                .andExpect(jsonPath("$.unreadCount").value(1));

        mockMvc.perform(get("/api/me/notifications").session(assignee()))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[1].read").value(true));
    }

    @Test
    @DisplayName("사업으로 거르면 그 사업 알림만 나오고 안 읽은 건수도 그 범위다")
    void 사업으로_거른다() throws Exception {
        insertNotification("t-active@example.com", "TBIZ", "ASSIGNED", "이 사업 알림", "2026-11-20T09:00:00+09:00", false);
        insertNotification("t-active@example.com", null, "APPROVED", "사업 없는 알림", "2026-11-21T09:00:00+09:00", false);

        mockMvc.perform(get("/api/me/notifications")
                        .param("businessId", String.valueOf(idOf("businesses", "TBIZ")))
                        .session(assignee()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].title").value("이 사업 알림"))
                .andExpect(jsonPath("$.unreadCount").value(1));

        mockMvc.perform(get("/api/me/notifications").session(assignee()))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.unreadCount").value(2));
    }

    @Test
    @DisplayName("size가 100을 넘거나 page가 1보다 작으면 400이다")
    void 잘못된_쪽_조건은_거부한다() throws Exception {
        mockMvc.perform(get("/api/me/notifications").param("size", "101").session(assignee()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
        mockMvc.perform(get("/api/me/notifications").param("page", "0").session(assignee()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
    }

    @Test
    @DisplayName("승인 대기 계정은 알림함에 접근할 수 없다")
    void 승인_대기는_접근할_수_없다() throws Exception {
        MockHttpSession pending = login("t-pending1@example.com", "테스트대기1");

        mockMvc.perform(get("/api/me/notifications").session(pending))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("APPROVAL_REQUIRED"));
    }

    // =====================================================
    // NTF02 읽음 처리
    // =====================================================

    @Test
    @DisplayName("id로 읽음 처리하면 남의 알림은 건너뛰고 같은 요청은 0건이다")
    void id로_읽음_처리한다() throws Exception {
        Long mine = insertNotification("t-active@example.com", "TBIZ", "ASSIGNED", "내 알림", "2026-11-20T09:00:00+09:00", false);
        Long others = insertNotification("t-lead1@example.com", "TBIZ", "ASSIGNED", "남의 알림", "2026-11-20T09:00:00+09:00", false);
        MockHttpSession session = assignee();
        String body = """
                {"ids":["%d","%d","999999"]}""".formatted(mine, others);

        mockMvc.perform(post("/api/me/notifications/read").session(session)
                        .contentType(MediaType.APPLICATION_JSON).content(body).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readCount").value(1));
        mockMvc.perform(post("/api/me/notifications/read").session(session)
                        .contentType(MediaType.APPLICATION_JSON).content(body).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readCount").value(0));

        assertThat(unreadCountOf("t-active@example.com")).isZero();
        assertThat(unreadCountOf("t-lead1@example.com")).isEqualTo(1);
    }

    @Test
    @DisplayName("all은 사업을 같이 보내면 그 사업의 안 읽은 알림만 읽음 처리한다")
    void 전부_읽음은_사업_범위만_처리한다() throws Exception {
        insertNotification("t-active@example.com", "TBIZ", "ASSIGNED", "알림 1", "2026-11-20T09:00:00+09:00", false);
        insertNotification("t-active@example.com", "TBIZ", "APPROVED", "알림 2", "2026-11-21T09:00:00+09:00", false);
        insertNotification("t-active@example.com", null, "APPROVED", "사업 없는 알림", "2026-11-22T09:00:00+09:00", false);

        mockMvc.perform(post("/api/me/notifications/read").session(assignee())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"all":true,"businessId":"%d"}""".formatted(idOf("businesses", "TBIZ")))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readCount").value(2));

        assertThat(unreadCountOf("t-active@example.com")).isEqualTo(1);
    }

    @Test
    @DisplayName("ids와 all을 둘 다 보내거나 둘 다 안 보내면 422다")
    void ids와_all은_하나만_받는다() throws Exception {
        MockHttpSession session = assignee();
        for (String body : List.of("""
                {"ids":["1"],"all":true}""", "{}")) {
            mockMvc.perform(post("/api/me/notifications/read").session(session)
                            .contentType(MediaType.APPLICATION_JSON).content(body).with(csrf()))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
        }
    }

    @Test
    @DisplayName("ids는 1개 이상 100개 이하이고 숫자 형식이어야 한다")
    void ids_개수와_형식을_본다() throws Exception {
        MockHttpSession session = assignee();
        String tooMany = IntStream.rangeClosed(1, 101).mapToObj(i -> "\"" + i + "\"")
                .collect(Collectors.joining(","));
        for (String body : List.of("{\"ids\":[]}", "{\"ids\":[" + tooMany + "]}", "{\"ids\":[\"abc\"]}")) {
            mockMvc.perform(post("/api/me/notifications/read").session(session)
                            .contentType(MediaType.APPLICATION_JSON).content(body).with(csrf()))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
        }
    }

    // =====================================================
    // 알림이 만들어지는 시점: 리더 확인
    // =====================================================

    private Long insertCourse(String externalKey) {
        jdbc.update("""
                INSERT INTO courses
                    (business_id, external_key, name, start_date, end_date,
                     capacity, length_type, org_unit_id)
                VALUES (?, ?, ?, ?, ?, 30, 'LONG', ?)
                """,
                idOf("businesses", "TBIZ"), externalKey, "예시 과정 " + externalKey,
                Date.valueOf(LocalDate.now().minusMonths(1)),
                Date.valueOf(LocalDate.now().plusMonths(1)),
                idOf("org_units", "TORG1"));
        return jdbc.queryForObject(
                "SELECT id FROM courses WHERE external_key = ?", Long.class, externalKey);
    }

    /** 확인이 필요한 할 일 하나를 넣는다. */
    private Long insertReviewTask(Long courseId, String title) {
        Date due = Date.valueOf(LocalDate.now().plusDays(3));
        jdbc.update("""
                INSERT INTO tasks
                    (business_id, course_id, area_id, title, needs_review, cycle_no,
                     base_date, offset_days, raw_date, due_date, shift_reasons, status, base_type)
                VALUES (?, ?, ?, ?, true, 0, ?, 0, ?, ?, '{}', 'TODO', 'START')
                """,
                idOf("businesses", "TBIZ"), courseId, idOf("areas", "TAREA1"), title, due, due, due);
        return jdbc.queryForObject(
                "SELECT id FROM tasks WHERE course_id = ? AND title = ?", Long.class, courseId, title);
    }

    private void assign(Long taskId, String email) {
        jdbc.update("INSERT INTO task_assignees (task_id, user_id) VALUES (?, ?)", taskId, userId(email));
    }

    private int versionOf(Long taskId) {
        return jdbc.queryForObject("SELECT version FROM tasks WHERE id = ?", Integer.class, taskId);
    }

    private ResultActions act(MockHttpSession session, Long taskId, String action, String body)
            throws Exception {
        return mockMvc.perform(post("/api/tasks/" + taskId + "/" + action)
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(csrf()));
    }

    @Test
    @DisplayName("리더가 확인하면 완료한 담당자에게 APPROVED 알림이 간다")
    void 리더_확인은_완료한_사람에게_알린다() throws Exception {
        Long taskId = insertReviewTask(insertCourse("C-0001"), "확인 필요한 일");
        assign(taskId, "t-active@example.com");
        act(assignee(), taskId, "complete", """
                {"memo":"","version":%d}""".formatted(versionOf(taskId))).andExpect(status().isOk());
        reload();

        act(leader1(), taskId, "review", """
                {"version":%d}""".formatted(versionOf(taskId))).andExpect(status().isOk());

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT user_id, kind, title, target_type, target_id, read_at FROM notifications");
        assertThat(rows).hasSize(1);
        Map<String, Object> row = rows.get(0);
        assertThat(row.get("user_id")).isEqualTo(userId("t-active@example.com"));
        assertThat(row.get("kind")).isEqualTo("APPROVED");
        assertThat(row.get("title")).isEqualTo("확인 필요한 일");
        assertThat(row.get("target_type")).isEqualTo("TASK");
        assertThat(row.get("target_id")).isEqualTo(taskId);
        assertThat(row.get("read_at")).isNull();
    }

    @Test
    @DisplayName("완료한 사람이 직접 확인하면 알림을 만들지 않는다")
    void 본인_확인은_알리지_않는다() throws Exception {
        Long taskId = insertReviewTask(insertCourse("C-0001"), "관리자가 처리한 일");
        assign(taskId, "t-admin@example.com");
        act(admin(), taskId, "complete", """
                {"memo":"","version":%d}""".formatted(versionOf(taskId))).andExpect(status().isOk());
        reload();

        act(admin(), taskId, "review", """
                {"version":%d}""".formatted(versionOf(taskId))).andExpect(status().isOk());

        Long count = jdbc.queryForObject("SELECT count(*) FROM notifications", Long.class);
        assertThat(count).isZero();
    }

    // =====================================================
    // 알림이 만들어지는 시점: 과정 담당 배정
    // =====================================================

    private String courseBody(String externalKey, String assigneesJson) {
        return """
                {"businessId":"%d","externalKey":"%s","name":"예시 과정","startDate":"2026-03-02",
                 "endDate":"2026-06-30","capacity":30,"lengthType":"LONG","orgUnitId":"%d",
                 "assignees":%s}"""
                .formatted(idOf("businesses", "TBIZ"), externalKey, idOf("org_units", "TORG1"),
                        assigneesJson);
    }

    private long assignedCount(String email) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM notifications WHERE kind = 'ASSIGNED' AND user_id = ?",
                Long.class, userId(email));
    }

    @Test
    @DisplayName("과정을 등록하면 담당자에게 ASSIGNED 알림이 가고 배정한 본인은 제외한다")
    void 과정_등록은_담당자에게_알린다() throws Exception {
        String assignees = """
                [{"areaId":"%d","userIds":["%d","%d"]}]"""
                .formatted(idOf("areas", "TAREA1"), userId("t-active@example.com"), userId("t-admin@example.com"));

        MvcResult result = mockMvc.perform(post("/api/admin/courses").session(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseBody("C-0001", assignees)).with(csrf()))
                .andExpect(status().isCreated())
                .andReturn();
        String courseId = JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8),
                "$.course.id");

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT user_id, title, target_type, target_id FROM notifications WHERE kind = 'ASSIGNED'");
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("user_id")).isEqualTo(userId("t-active@example.com"));
        assertThat(rows.get(0).get("title")).isEqualTo("예시 과정");
        assertThat(rows.get(0).get("target_type")).isEqualTo("COURSE");
        assertThat(rows.get(0).get("target_id")).isEqualTo(Long.valueOf(courseId));
    }

    @Test
    @DisplayName("담당자를 바꾸면 새로 추가된 사람에게만 알림이 간다")
    void 담당_변경은_새_담당자에게만_알린다() throws Exception {
        MockHttpSession session = admin();
        Long areaId = idOf("areas", "TAREA1");
        MvcResult result = mockMvc.perform(post("/api/admin/courses").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(courseBody("C-0001", """
                                [{"areaId":"%d","userIds":["%d"]}]"""
                                .formatted(areaId, userId("t-active@example.com"))))
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andReturn();
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        String courseId = JsonPath.read(body, "$.course.id");
        int version = JsonPath.read(body, "$.course.version");

        mockMvc.perform(patch("/api/admin/courses/" + courseId).session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"assignees":[{"areaId":"%d","userIds":["%d","%d"]}],"version":%d}"""
                                .formatted(areaId, userId("t-active@example.com"),
                                        userId("t-lead1@example.com"), version))
                        .with(csrf()))
                .andExpect(status().isOk());

        assertThat(assignedCount("t-active@example.com")).isEqualTo(1);
        assertThat(assignedCount("t-lead1@example.com")).isEqualTo(1);
    }

    // =====================================================
    // 알림이 만들어지는 시점: CSV 가져오기
    // =====================================================

    private static final String IMPORT_HEADER = "external_key,business,name,start_date,end_date,"
            + "capacity,length_type,org_unit,assignee_TAREA1,assignee_TAREA2";

    /** 영역 1은 t-active, 영역 2는 t-lead1이 담당하는 과정 한 줄. 종료일만 바꿔 다시 쓴다. */
    private String importCsv(String endDate) {
        return IMPORT_HEADER + "\n" + String.join(",", "N-0001~1", "테스트 사업", "가져온 과정",
                "2026-03-02", endDate, "30", "단기", "테스트 조직 1",
                "t-active@example.com", "t-lead1@example.com") + "\n";
    }

    /** 미리보기를 올린 뒤 그 결과를 그대로 적용한다. */
    private void importAndApply(MockHttpSession session, String csv, String key) throws Exception {
        MvcResult preview = mockMvc.perform(multipart("/api/admin/courses/import")
                        .file(new MockMultipartFile("file", "courses.csv", "text/csv",
                                csv.getBytes(StandardCharsets.UTF_8)))
                        .param("dryRun", "true")
                        .session(session)
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andReturn();
        String body = preview.getResponse().getContentAsString(StandardCharsets.UTF_8);
        String jobId = JsonPath.read(body, "$.id");
        String revision = JsonPath.read(body, "$.previewRevision");

        mockMvc.perform(post("/api/admin/imports/{id}/apply", jobId)
                        .session(session)
                        .with(csrf())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"skipErrorRows":false,"previewRevision":"%s"}""".formatted(revision)))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("과정 CSV를 가져오면 담당자에게 ASSIGNED 알림이 간다")
    void 가져오기는_담당자에게_알린다() throws Exception {
        importAndApply(admin(), importCsv("2026-06-30"), "key-1");

        Long courseId = jdbc.queryForObject(
                "SELECT id FROM courses WHERE external_key = 'N-0001~1'", Long.class);
        assertThat(assignedCount("t-active@example.com")).isEqualTo(1);
        assertThat(assignedCount("t-lead1@example.com")).isEqualTo(1);
        Long targetId = jdbc.queryForObject("""
                SELECT target_id FROM notifications
                 WHERE kind = 'ASSIGNED' AND user_id = ?
                """, Long.class, userId("t-active@example.com"));
        assertThat(targetId).isEqualTo(courseId);
    }

    @Test
    @DisplayName("담당자가 그대로인 과정을 종료일만 바꿔 다시 가져오면 알림이 늘지 않는다")
    void 담당자_변경_없는_재가져오기는_알리지_않는다() throws Exception {
        MockHttpSession session = admin();
        importAndApply(session, importCsv("2026-06-30"), "key-1");
        importAndApply(session, importCsv("2026-07-14"), "key-2");

        reload();
        String endDate = jdbc.queryForObject(
                "SELECT end_date::text FROM courses WHERE external_key = 'N-0001~1'", String.class);
        assertThat(endDate).isEqualTo("2026-07-14");
        assertThat(assignedCount("t-active@example.com")).isEqualTo(1);
        assertThat(assignedCount("t-lead1@example.com")).isEqualTo(1);
    }
}
