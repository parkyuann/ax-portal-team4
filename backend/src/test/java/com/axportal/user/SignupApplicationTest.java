package com.axportal.user;

import com.axportal.user.domain.UserStatus;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 가입 신청 조회(AUTH08)와 재신청(AUTH10) 테스트.
 *
 * 조직과 영역은 사전등록에서 오는 배정 사실이라 신청자가 고르지 않는다.
 * 재신청 요청은 version 하나뿐이고, 조직 선택 목록(AUTH09)은 폐기했다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class SignupApplicationTest {

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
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

    private Long orgUnitId(String code) {
        return jdbc.queryForObject("SELECT id FROM org_units WHERE code = ?", Long.class, code);
    }

    private Long areaId(String code) {
        return jdbc.queryForObject("SELECT id FROM areas WHERE code = ?", Long.class, code);
    }

    private int applicationVersion(String email, String status) {
        return jdbc.queryForObject("""
                SELECT version FROM signup_applications
                 WHERE user_id = (SELECT id FROM users WHERE email = ?)
                   AND status = ?""",
                Integer.class, email, status);
    }

    private String reapplyBody(int version) {
        return """
                {"version":%d}""".formatted(version);
    }

    // =====================================================
    // AUTH08 가입 상태 조회
    // =====================================================

    @Test
    @DisplayName("가입 상태 조회에 배정 조직과 영역이 담긴다")
    void 가입_상태에_조직과_영역이_담긴다() throws Exception {
        MockHttpSession session = login("t-pending1@example.com", "테스트대기1");

        mockMvc.perform(get("/api/me/application").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.orgUnit.id").value(String.valueOf(orgUnitId("TORG1"))))
                .andExpect(jsonPath("$.areaIds[0]").value(String.valueOf(areaId("TAREA1"))))
                .andExpect(jsonPath("$.requestedRole").value("ASSIGNEE"));
    }

    @Test
    @DisplayName("거절된 사람은 사유를 함께 받는다")
    void 거절된_사람은_사유를_받는다() throws Exception {
        MockHttpSession session = login("t-rejected@example.com", "테스트거절1");

        mockMvc.perform(get("/api/me/application").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectionReason").isNotEmpty())
                .andExpect(jsonPath("$.reviewedAt").isNotEmpty());
    }

    // =====================================================
    // AUTH11 최초 로그인의 신청 자동 생성
    // =====================================================

    @Test
    @DisplayName("자동 생성된 신청에 사전등록 조직이 복사된다")
    void 자동_생성된_신청에_조직이_복사된다() throws Exception {
        MockHttpSession session = login("t-pending3@example.com", "테스트대기3");

        // 신청 행이 없던 사람이다. 로그인으로 생긴 신청이 사전등록 조직을 들고 있어야
        // 승인자가 범위를 판정할 수 있다
        mockMvc.perform(get("/api/me/application").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orgUnit.id").value(String.valueOf(orgUnitId("TORG1"))))
                .andExpect(jsonPath("$.areaIds[0]").value(String.valueOf(areaId("TAREA1"))));
    }

    // =====================================================
    // AUTH10 재신청
    // =====================================================

    @Test
    @DisplayName("거절된 사람이 재신청하면 사전등록 조직으로 신청이 생긴다")
    void 재신청하면_사전등록_조직으로_신청이_생긴다() throws Exception {
        MockHttpSession session = login("t-rejected@example.com", "테스트거절1");
        int version = applicationVersion("t-rejected@example.com", "REJECTED");

        mockMvc.perform(post("/api/me/application/reapply")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reapplyBody(version))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.orgUnit.id").value(String.valueOf(orgUnitId("TORG1"))))
                .andExpect(jsonPath("$.areaIds[0]").value(String.valueOf(areaId("TAREA1"))));

        assertThat(userRepository.findByEmail("t-rejected@example.com").orElseThrow()
                .getStatus()).isEqualTo(UserStatus.PENDING);

        // 거절 기록은 지우지 않는다. 새 행이 늘어난다
        Integer total = jdbc.queryForObject("""
                SELECT count(*) FROM signup_applications
                 WHERE user_id = (SELECT id FROM users WHERE email = ?)""",
                Integer.class, "t-rejected@example.com");
        assertThat(total).isEqualTo(2);
    }

    @Test
    @DisplayName("재신청 version이 맞지 않으면 409다")
    void 재신청_버전이_틀리면_거부한다() throws Exception {
        MockHttpSession session = login("t-rejected@example.com", "테스트거절1");
        int version = applicationVersion("t-rejected@example.com", "REJECTED");

        mockMvc.perform(post("/api/me/application/reapply")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reapplyBody(version + 1))
                        .with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("VERSION_CONFLICT"));
    }

    @Test
    @DisplayName("승인 대기 중인 사람은 재신청할 수 없다")
    void 대기_중인_사람은_재신청할_수_없다() throws Exception {
        MockHttpSession session = login("t-pending1@example.com", "테스트대기1");

        mockMvc.perform(post("/api/me/application/reapply")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(reapplyBody(0))
                        .with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_APPLICATION_STATE"));
    }

    @Test
    @DisplayName("재신청 요청은 조직을 받지 않는다")
    void 재신청에_조직을_보내도_무시한다() throws Exception {
        MockHttpSession session = login("t-rejected@example.com", "테스트거절1");
        int version = applicationVersion("t-rejected@example.com", "REJECTED");

        // 정의되지 않은 필드는 명세 1.1에 따라 422다.
        // 조직을 끼워 넣어 다른 조직으로 신청하는 경로를 막는다
        mockMvc.perform(post("/api/me/application/reapply")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orgUnitId":"%d","version":%d}"""
                                .formatted(orgUnitId("TORG2"), version))
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent());
    }
}