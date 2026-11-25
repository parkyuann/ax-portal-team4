package com.axportal.auth;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * AUTH07 컨텍스트 전환과 세션 유지.
 *
 * 픽스처에 사업이 하나뿐이라 사업 간 전환은 다루지 않는다. 짝 검사 자체는
 * ContextValidationTest에서 본다. 여기서는 세션에 남고 /me가 그 값을 쓰는지,
 * 권한 밖 요청이 막히는지를 본다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class ContextSwitchTest {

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

    private String businessId(String code) {
        return String.valueOf(
                jdbc.queryForObject("SELECT id FROM businesses WHERE code = ?", Long.class, code));
    }

    private String roleId(String email) {
        return String.valueOf(jdbc.queryForObject("""
                SELECT id FROM user_roles
                 WHERE user_id = (SELECT id FROM users WHERE email = ?)""",
                Long.class, email));
    }

    private String body(String businessId, String roleAssignmentId) {
        return roleAssignmentId == null
                ? """
                  {"businessId":"%s","roleAssignmentId":null}""".formatted(businessId)
                : """
                  {"businessId":"%s","roleAssignmentId":"%s"}"""
                  .formatted(businessId, roleAssignmentId);
    }

    // =====================================================
    // 기본값
    // =====================================================

    @Test
    @DisplayName("로그인하면 활성 사업과 역할이 채워진다")
    void 로그인하면_기본_컨텍스트가_내려온다() throws Exception {
        MockHttpSession session = login("t-lead1@example.com", "테스트리더1");

        mockMvc.perform(get("/api/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeBusinessId").value(businessId("TBIZ")))
                .andExpect(jsonPath("$.activeRoleAssignmentId")
                        .value(roleId("t-lead1@example.com")));
    }

    @Test
    @DisplayName("일반 계정은 /me의 readOnly가 false다")
    void 일반_계정은_읽기_전용이_아니다() throws Exception {
        MockHttpSession session = login("t-lead1@example.com", "테스트리더1");

        mockMvc.perform(get("/api/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readOnly").value(false));
    }

    @Test
    @DisplayName("읽기 전용 계정은 /me의 readOnly가 true다")
    void 읽기_전용_계정은_표시가_내려온다() throws Exception {
        // 로그인이 사용자를 읽어 가기 전에 바꿔야 영속성 컨텍스트에 옛 값이 남지 않는다
        jdbc.update("UPDATE users SET read_only = true WHERE email = 't-lead1@example.com'");
        MockHttpSession session = login("t-lead1@example.com", "테스트리더1");

        mockMvc.perform(get("/api/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readOnly").value(true));
    }

    @Test
    @DisplayName("읽기 전용 계정도 컨텍스트를 전환할 수 있다. 세션 상태만 바꾸는 요청이다")
    void 읽기_전용_계정도_컨텍스트를_전환한다() throws Exception {
        jdbc.update("UPDATE users SET read_only = true WHERE email = 't-lead1@example.com'");
        MockHttpSession session = login("t-lead1@example.com", "테스트리더1");

        mockMvc.perform(patch("/api/me/context").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(businessId("TBIZ"), roleId("t-lead1@example.com")))
                        .with(csrf()))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("역할 응답에 businessId가 담긴다")
    void 역할에_사업이_담긴다() throws Exception {
        MockHttpSession session = login("t-lead1@example.com", "테스트리더1");

        mockMvc.perform(get("/api/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.roles[0].businessId").value(businessId("TBIZ")));
    }

    @Test
    @DisplayName("GLOBAL 역할의 businessId는 null이다")
    void 전역_역할은_사업이_없다() throws Exception {
        MockHttpSession session = login("t-admin@example.com", "테스트관리자");

        // 관리자는 특정 사업에 묶이지 않는다. 프런트는 이 값을 보고 모든 사업에서 쓴다
        mockMvc.perform(get("/api/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.roles[0].scopeType").value("GLOBAL"))
                .andExpect(jsonPath("$.user.roles[0].businessId").doesNotExist());
    }

    @Test
    @DisplayName("조직·영역이 없는 GLOBAL 조회자도 활성 사업이 기본 컨텍스트로 잡힌다")
    void 전역_조회자도_사업이_잡힌다() throws Exception {
        // 픽스처에 GLOBAL VIEWER가 없어 이 테스트 안에서 만든다. @Transactional이라 롤백된다
        String email = "t-viewer@example.com";
        jdbc.update("""
                INSERT INTO users (name, email, provider, provider_id, status)
                VALUES ('테스트조회자', ?, 'TEST', ?, 'ACTIVE')""", email, email);
        jdbc.update("""
                INSERT INTO user_roles (user_id, role, scope_type)
                SELECT id, 'VIEWER', 'GLOBAL' FROM users WHERE email = ?""", email);

        MockHttpSession session = login(email, "테스트조회자");

        // 소속 조직·담당 영역이 없어도 GLOBAL 역할이 있으면 사업 전체가 보여야 한다
        mockMvc.perform(get("/api/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeBusinessId").value(businessId("TBIZ")));
    }

    // =====================================================
    // 전환
    // =====================================================

    @Test
    @DisplayName("컨텍스트를 바꾸면 다음 조회까지 유지된다")
    void 전환한_값이_세션에_남는다() throws Exception {
        MockHttpSession session = login("t-lead1@example.com", "테스트리더1");
        String role = roleId("t-lead1@example.com");

        mockMvc.perform(patch("/api/me/context")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(businessId("TBIZ"), role))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeRoleAssignmentId").value(role));

        mockMvc.perform(get("/api/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeRoleAssignmentId").value(role));
    }

    @Test
    @DisplayName("역할 없이 보기를 고르면 기본 역할로 되돌아가지 않는다")
    void 역할_없음_선택이_유지된다() throws Exception {
        MockHttpSession session = login("t-lead1@example.com", "테스트리더1");

        mockMvc.perform(patch("/api/me/context")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(businessId("TBIZ"), null))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeRoleAssignmentId").doesNotExist());

        // 고른 적 없음과 역할 없음을 가르지 않으면 여기서 기본 역할이 되살아난다
        mockMvc.perform(get("/api/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeRoleAssignmentId").doesNotExist());
    }

    // =====================================================
    // 거부
    // =====================================================

    @Test
    @DisplayName("남의 역할을 고르면 403이다")
    void 남의_역할은_거부한다() throws Exception {
        MockHttpSession session = login("t-lead1@example.com", "테스트리더1");

        mockMvc.perform(patch("/api/me/context")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(businessId("TBIZ"), roleId("t-lead2@example.com")))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("없는 사업을 고르면 403이다")
    void 없는_사업은_거부한다() throws Exception {
        MockHttpSession session = login("t-lead1@example.com", "테스트리더1");

        // 404로 답하면 어떤 ID가 존재하는지 흘린다
        mockMvc.perform(patch("/api/me/context")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("999999", null))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("businessId가 빠지면 422다")
    void 사업이_빠지면_거부한다() throws Exception {
        MockHttpSession session = login("t-lead1@example.com", "테스트리더1");

        mockMvc.perform(patch("/api/me/context")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"roleAssignmentId":null}""")
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("승인 대기자는 컨텍스트를 바꿀 수 없다")
    void 대기자는_거부한다() throws Exception {
        MockHttpSession session = login("t-pending1@example.com", "테스트대기1");

        // UserStatusFilter가 막는다. /api/me/context는 면제 경로가 아니다
        mockMvc.perform(patch("/api/me/context")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("1", null))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("APPROVAL_REQUIRED"));
    }

    @Test
    @DisplayName("로그인하지 않으면 401이다")
    void 비로그인은_거부한다() throws Exception {
        mockMvc.perform(patch("/api/me/context")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("1", null))
                        .with(csrf()))
                .andExpect(status().isUnauthorized());
    }
}