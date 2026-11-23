package com.axportal.user;

import com.axportal.user.domain.User;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * USR04 관리자의 사용자 수정.
 *
 * PATCH라 보내지 않은 필드가 그대로 남는지가 핵심이다. 상태만 바꾸려 했는데
 * 소속이 날아가면 관리자가 모르는 사이에 사람이 조직에서 빠진다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class AdminUserUpdateTest {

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

    private MockHttpSession loginAsAdmin() throws Exception {
        return login("t-admin@example.com", "테스트관리자");
    }

    private User user(String email) {
        return userRepository.findByEmail(email).orElseThrow();
    }

    private Long orgUnitId(String code) {
        return jdbc.queryForObject("SELECT id FROM org_units WHERE code = ?", Long.class, code);
    }

    private Long areaId(String code) {
        return jdbc.queryForObject("SELECT id FROM areas WHERE code = ?", Long.class, code);
    }

    private Long roleId(String email) {
        return jdbc.queryForObject("""
                SELECT id FROM user_roles
                 WHERE user_id = (SELECT id FROM users WHERE email = ?)""",
                Long.class, email);
    }

    private org.springframework.test.web.servlet.ResultActions patchUser(
            MockHttpSession session, User target, String body) throws Exception {
        return mockMvc.perform(patch("/api/admin/users/" + target.getId())
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(csrf()));
    }

    // =====================================================
    // 보내지 않은 필드는 그대로 둔다
    // =====================================================

    @Test
    @DisplayName("상태만 보내면 소속과 영역은 그대로다")
    void 보내지_않은_필드는_유지된다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        User target = user("t-active@example.com");   // TORG1 + TAREA1

        patchUser(session, target, """
                {"status":"INACTIVE","version":%d}""".formatted(target.getVersion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"))
                .andExpect(jsonPath("$.orgUnitId").value(String.valueOf(orgUnitId("TORG1"))))
                .andExpect(jsonPath("$.areaIds[0]").value(String.valueOf(areaId("TAREA1"))));
    }

    @Test
    @DisplayName("orgUnitId에 null을 보내면 소속이 비워진다")
    void 널을_보내면_소속을_비운다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        User target = user("t-active@example.com");

        // 안 보낸 것과 null을 보낸 것이 다른 뜻이다
        patchUser(session, target, """
                {"orgUnitId":null,"version":%d}""".formatted(target.getVersion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orgUnitId").doesNotExist());
    }

    @Test
    @DisplayName("소속을 다른 조직으로 옮긴다")
    void 소속을_옮긴다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        User target = user("t-active@example.com");

        patchUser(session, target, """
                {"orgUnitId":"%d","version":%d}"""
                .formatted(orgUnitId("TORG2"), target.getVersion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orgUnitId").value(String.valueOf(orgUnitId("TORG2"))));
    }

    @Test
    @DisplayName("담당 영역을 통째로 바꾼다")
    void 영역을_교체한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        User target = user("t-active@example.com");   // TAREA1

        patchUser(session, target, """
                {"areaIds":["%d"],"version":%d}"""
                .formatted(areaId("TAREA2"), target.getVersion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.areaIds.length()").value(1))
                .andExpect(jsonPath("$.areaIds[0]").value(String.valueOf(areaId("TAREA2"))));
    }

    @Test
    @DisplayName("빈 영역 목록은 전부 해제한다")
    void 빈_영역은_전부_해제한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        User target = user("t-active@example.com");

        patchUser(session, target, """
                {"areaIds":[],"version":%d}""".formatted(target.getVersion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.areaIds.length()").value(0));
    }

    @Test
    @DisplayName("역할을 통째로 바꾼다")
    void 역할을_교체한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        User target = user("t-active@example.com");   // ASSIGNEE
        Long torg1 = orgUnitId("TORG1");

        patchUser(session, target, """
                {"roles":[{"role":"LEADER","scopeType":"ORG_UNIT","scopeId":"%d"}],"version":%d}"""
                .formatted(torg1, target.getVersion()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles.length()").value(1))
                .andExpect(jsonPath("$.roles[0].role").value("LEADER"));
    }

    // =====================================================
    // 막는 것
    // =====================================================

    @Test
    @DisplayName("승인 대기자를 활성으로 바꿀 수 없다")
    void 대기자를_활성화할_수_없다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        User target = user("t-pending1@example.com");

        // 여기서 올리면 승인(USR03)의 신청 확인과 역할 부여 검사를 건너뛴다
        patchUser(session, target, """
                {"status":"ACTIVE","version":%d}""".formatted(target.getVersion()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INVALID_USER_STATE"));
    }

    @Test
    @DisplayName("status에 PENDING을 보내면 422다")
    void 허용되지_않은_상태는_거부한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        User target = user("t-active@example.com");

        patchUser(session, target, """
                {"status":"PENDING","version":%d}""".formatted(target.getVersion()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("자기 자신을 비활성으로 바꿀 수 없다")
    void 스스로_비활성화할_수_없다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        User target = user("t-admin@example.com");

        // UserStatusFilter가 다음 요청부터 막아 스스로 되돌릴 수 없다
        patchUser(session, target, """
                {"status":"INACTIVE","version":%d}""".formatted(target.getVersion()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("SELF_DEACTIVATE"));
    }

    @Test
    @DisplayName("자기 관리자 역할을 뺄 수 없다")
    void 스스로_관리자_역할을_뺄_수_없다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        User target = user("t-admin@example.com");

        // 관리자를 만드는 경로가 이 API뿐이라 마지막 관리자가 떼면 되돌릴 수 없다
        patchUser(session, target, """
                {"roles":[],"version":%d}""".formatted(target.getVersion()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("SELF_ADMIN_REMOVAL"));
    }

    @Test
    @DisplayName("리더는 이 API를 쓸 수 없다")
    void 리더는_쓸_수_없다() throws Exception {
        MockHttpSession session = login("t-lead1@example.com", "테스트리더1");
        User target = user("t-active@example.com");

        patchUser(session, target, """
                {"status":"INACTIVE","version":%d}""".formatted(target.getVersion()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("version이 다르면 409다")
    void 버전이_다르면_거부한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        User target = user("t-active@example.com");

        patchUser(session, target, """
                {"status":"INACTIVE","version":%d}""".formatted(target.getVersion() + 1))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("VERSION_CONFLICT"));
    }

    @Test
    @DisplayName("없는 사용자는 404다")
    void 없는_사용자는_404다() throws Exception {
        MockHttpSession session = loginAsAdmin();

        mockMvc.perform(patch("/api/admin/users/999999")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"INACTIVE","version":0}""")
                        .with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("비활성으로 바꾸면 DB에도 남는다")
    void 비활성_전환이_저장된다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        User target = user("t-active@example.com");

        patchUser(session, target, """
                {"status":"INACTIVE","version":%d}""".formatted(target.getVersion()))
                .andExpect(status().isOk());

        assertThat(user("t-active@example.com").getStatus()).isEqualTo(UserStatus.INACTIVE);
        // 역할은 건드리지 않았으므로 그대로다
        assertThat(roleId("t-active@example.com")).isNotNull();
    }
}