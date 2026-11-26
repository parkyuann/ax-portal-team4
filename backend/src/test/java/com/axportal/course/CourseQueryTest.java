package com.axportal.course;

import java.sql.Date;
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

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CRS01 목록과 CRS02 상세. 역할마다 보이는 범위가 다른 것을 본다.
 *
 * 픽스처의 역할은 이렇다.
 *   t-admin     관리자(GLOBAL)
 *   t-lead1     조직 1 범위 리더
 *   t-lead2     조직 2 범위 리더
 *   t-arealead  영역 1 범위 리더
 *   t-active    담당자(조직 1)
 *
 * 과정은 테스트마다 필요한 것만 직접 넣는다. 등록 API를 거치면 할 일까지 만들어져
 * 조회와 상관없는 이유로 느려지고, 템플릿 상태에 결과가 끌려다닌다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class CourseQueryTest {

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

    private MockHttpSession leader2() throws Exception {
        return login("t-lead2@example.com", "테스트리더2");
    }

    private MockHttpSession areaLeader() throws Exception {
        return login("t-arealead@example.com", "테스트영역리더");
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

    /** 기간은 오늘(2026-11-15 기준)과 겹치는 값으로 둔다. status 테스트만 따로 넣는다. */
    private Long insertCourse(String externalKey, String orgCode) {
        return insertCourse(externalKey, orgCode, "2026-11-01", "2026-12-31");
    }

    private Long insertCourse(String externalKey, String orgCode, String start, String end) {
        jdbc.update("""
                INSERT INTO courses
                    (business_id, external_key, name, start_date, end_date,
                     capacity, length_type, org_unit_id)
                VALUES (?, ?, ?, ?, ?, 30, 'LONG', ?)
                """,
                businessId(), externalKey, "예시 과정 " + externalKey,
                Date.valueOf(start), Date.valueOf(end), idOf("org_units", orgCode));
        return jdbc.queryForObject(
                "SELECT id FROM courses WHERE external_key = ?", Long.class, externalKey);
    }

    private void assign(Long courseId, String areaCode, String email) {
        jdbc.update("INSERT INTO course_assignees (course_id, area_id, user_id) VALUES (?, ?, ?)",
                courseId, idOf("areas", areaCode), userId(email));
    }

    /** 운영이 끝난 조직으로 바꾼다. 컬럼 이름은 is_public이지만 뜻은 폐쇄다. */
    private void makeOrgUnitPublic(String orgCode) {
        jdbc.update("UPDATE org_units SET is_public = true WHERE code = ?", orgCode);
    }

    private org.springframework.test.web.servlet.ResultActions listAs(MockHttpSession session)
            throws Exception {
        return mockMvc.perform(get("/api/courses")
                .session(session)
                .param("businessId", String.valueOf(businessId())));
    }

    // =====================================================
    // CRS01 보이는 범위
    // =====================================================

    @Test
    @DisplayName("관리자는 모든 조직의 과정을 본다")
    void 관리자는_전체를_본다() throws Exception {
        insertCourse("C-0001", "TORG1");
        insertCourse("C-0002", "TORG2");

        listAs(admin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    @DisplayName("조직 범위 리더는 자기 조직의 과정만 본다")
    void 조직_리더는_자기_조직만_본다() throws Exception {
        insertCourse("C-0001", "TORG1");
        insertCourse("C-0002", "TORG2");

        listAs(leader1())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].externalKey").value("C-0001"));
    }

    @Test
    @DisplayName("폐쇄 조직의 과정은 다른 조직 리더에게도 보인다")
    void 전체_공개_조직은_모든_리더가_본다() throws Exception {
        insertCourse("C-0002", "TORG2");
        makeOrgUnitPublic("TORG2");

        listAs(leader1())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].externalKey").value("C-0002"));
    }

    @Test
    @DisplayName("영역 범위 리더는 다른 조직 과정 중 자기 영역 할 일이 없는 것은 보지 못한다")
    void 영역_리더는_소속_조직만_본다() throws Exception {
        // 질의응답 16번(11/4 최종). 소속 조직 과정은 보고, 다른 조직 과정은 자기 영역의
        // 할 일이 있을 때만 본다(ScopeByAreaTest). 여기 과정에는 할 일이 없다.
        // t-arealead는 영역 1 리더이고 소속은 조직 1이다
        insertCourse("C-0001", "TORG1");
        insertCourse("C-0002", "TORG2");

        listAs(areaLeader())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].externalKey").value("C-0001"));
    }

    @Test
    @DisplayName("담당자는 폐쇄 조직의 과정을 배정돼 있어도 보지 못한다")
    void 담당자는_폐쇄_조직을_못_본다() throws Exception {
        // 운영 측 답변 2026-10-30 3번. 폐쇄 조직은 관리자와 리더에게만 보인다
        Long courseId = insertCourse("C-0002", "TORG2");
        assign(courseId, "TAREA1", "t-active@example.com");
        makeOrgUnitPublic("TORG2");

        listAs(assignee())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/courses/" + courseId).session(assignee()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("담당자는 배정된 과정만 본다")
    void 담당자는_배정된_것만_본다() throws Exception {
        Long assigned = insertCourse("C-0001", "TORG1");
        insertCourse("C-0002", "TORG1");
        assign(assigned, "TAREA1", "t-active@example.com");

        listAs(assignee())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].externalKey").value("C-0001"));
    }

    @Test
    @DisplayName("보관한 과정은 목록에 나오지 않는다")
    void 보관한_과정은_빠진다() throws Exception {
        Long archived = insertCourse("C-0001", "TORG1");
        insertCourse("C-0002", "TORG1");
        jdbc.update("UPDATE courses SET archived_at = now(), archived_by = ? WHERE id = ?",
                userId("t-admin@example.com"), archived);

        listAs(admin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].externalKey").value("C-0002"));
    }

    // =====================================================
    // CRS01 거르기
    // =====================================================

    @Test
    @DisplayName("과정명과 외부 키로 찾는다")
    void 키워드로_찾는다() throws Exception {
        insertCourse("C-0001", "TORG1");
        insertCourse("C-0002", "TORG1");

        mockMvc.perform(get("/api/courses")
                        .session(admin())
                        .param("businessId", String.valueOf(businessId()))
                        .param("q", "C-0002"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].externalKey").value("C-0002"));
    }

    @Test
    @DisplayName("조직 단위로 거른다")
    void 조직으로_거른다() throws Exception {
        insertCourse("C-0001", "TORG1");
        insertCourse("C-0002", "TORG2");

        mockMvc.perform(get("/api/courses")
                        .session(admin())
                        .param("businessId", String.valueOf(businessId()))
                        .param("orgUnitId", String.valueOf(idOf("org_units", "TORG2"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].externalKey").value("C-0002"));
    }

    @Test
    @DisplayName("영역으로 거르면 그 영역에 담당자가 배정된 과정만 나온다")
    void 영역으로_거른다() throws Exception {
        Long first = insertCourse("C-0001", "TORG1");
        insertCourse("C-0002", "TORG1");
        assign(first, "TAREA1", "t-active@example.com");

        mockMvc.perform(get("/api/courses")
                        .session(admin())
                        .param("businessId", String.valueOf(businessId()))
                        .param("areaId", String.valueOf(idOf("areas", "TAREA1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].externalKey").value("C-0001"));
    }

    @Test
    @DisplayName("진행 상태로 거른다")
    void 상태로_거른다() throws Exception {
        insertCourse("C-END", "TORG1", "2026-01-01", "2026-02-01");
        insertCourse("C-NOW", "TORG1", "2026-11-01", "2026-12-31");
        insertCourse("C-SOON", "TORG1", "2027-01-01", "2027-02-01");
        MockHttpSession session = admin();

        mockMvc.perform(get("/api/courses")
                        .session(session)
                        .param("businessId", String.valueOf(businessId()))
                        .param("status", "ENDED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].externalKey").value("C-END"));

        mockMvc.perform(get("/api/courses")
                        .session(session)
                        .param("businessId", String.valueOf(businessId()))
                        .param("status", "UPCOMING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].externalKey").value("C-SOON"));
    }

    @Test
    @DisplayName("정의되지 않은 상태는 400이다")
    void 잘못된_상태는_거부한다() throws Exception {
        mockMvc.perform(get("/api/courses")
                        .session(admin())
                        .param("businessId", String.valueOf(businessId()))
                        .param("status", "FOO"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
    }

    @Test
    @DisplayName("size가 100을 넘으면 400이다")
    void 너무_큰_size는_거부한다() throws Exception {
        mockMvc.perform(get("/api/courses")
                        .session(admin())
                        .param("businessId", String.valueOf(businessId()))
                        .param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
    }

    // =====================================================
    // CRS02 상세
    // =====================================================

    @Test
    @DisplayName("범위 안의 과정은 상세로 볼 수 있다")
    void 범위_안은_볼_수_있다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");

        mockMvc.perform(get("/api/courses/" + courseId).session(leader1()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.externalKey").value("C-0001"));
    }

    @Test
    @DisplayName("다른 조직의 과정은 경로로 들어와도 막는다")
    void 범위_밖은_막는다() throws Exception {
        Long courseId = insertCourse("C-0002", "TORG2");

        mockMvc.perform(get("/api/courses/" + courseId).session(leader1()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("담당자는 배정되지 않은 과정의 상세를 볼 수 없다")
    void 담당자는_남의_과정을_못_본다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");

        mockMvc.perform(get("/api/courses/" + courseId).session(assignee()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("배정된 담당자는 상세를 본다")
    void 배정된_담당자는_본다() throws Exception {
        Long courseId = insertCourse("C-0001", "TORG1");
        assign(courseId, "TAREA1", "t-active@example.com");

        mockMvc.perform(get("/api/courses/" + courseId).session(assignee()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignees[0].areaId")
                        .value(String.valueOf(idOf("areas", "TAREA1"))));
    }

    @Test
    @DisplayName("없는 과정은 404다")
    void 없는_과정은_404다() throws Exception {
        mockMvc.perform(get("/api/courses/999999").session(admin()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("다른 조직 리더는 폐쇄 조직의 과정을 상세로 본다")
    void 전체_공개_조직_상세는_보인다() throws Exception {
        Long courseId = insertCourse("C-0002", "TORG2");
        makeOrgUnitPublic("TORG2");

        mockMvc.perform(get("/api/courses/" + courseId).session(leader1()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.externalKey").value("C-0002"));
    }
}