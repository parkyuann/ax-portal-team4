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

import java.util.Arrays;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 승인 권한 경계 테스트 (#31).
 * 세션과 UserStatusFilter 를 실제로 타야 의미가 있어 @SpringBootTest 로 띄운다.
 * 역할 배정은 이 테스트의 관심사가 아니라 roles 를 비워 보낸다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class ApprovalPermissionTest {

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

    private User user(String email) {
        return userRepository.findByEmail(email).orElseThrow();
    }

    /** 픽스처 ID 는 시퀀스에 따라 달라지므로 code 로 찾는다. */
    private Long orgUnitId(String code) {
        return jdbc.queryForObject("SELECT id FROM org_units WHERE code = ?", Long.class, code);
    }

    private Long areaId(String code) {
        return jdbc.queryForObject("SELECT id FROM areas WHERE code = ?", Long.class, code);
    }

    private String approveBody(Long orgUnitId, int version, Long... areaIds) {
        String areas = Arrays.stream(areaIds)
                .map(id -> "\"" + id + "\"")
                .collect(Collectors.joining(","));
        return """
                {"roles":[],"orgUnitId":"%d","areaIds":[%s],"version":%d}"""
                .formatted(orgUnitId, areas, version);
    }

    // =====================================================
    // 로그인·상태 경계
    // =====================================================

    @Test
    @DisplayName("사전등록에 없는 이메일은 로그인할 수 없다")
    void 미등록_사용자는_로그인할_수_없다() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"t-nobody@example.com","name":"없는사람"}""")
                        .with(csrf()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("EMPLOYEE_NOT_FOUND"));
    }

    @Test
    @DisplayName("승인 대기자는 업무 API 에 접근할 수 없다")
    void 승인_대기자는_업무_API에_접근할_수_없다() throws Exception {
        MockHttpSession session = login("t-pending1@example.com", "테스트대기일");
        User target = user("t-pending2@example.com");

        // UserStatusFilter 가 컨트롤러 앞에서 막으므로 바디 내용은 영향이 없다
        mockMvc.perform(post("/api/users/" + target.getId() + "/approve")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approveBody(orgUnitId("TORG2"), target.getVersion()))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("APPROVAL_REQUIRED"));
    }

    // =====================================================
    // 조직 리더 범위
    // =====================================================

    @Test
    @DisplayName("리더는 자기 조직 밖의 신청을 승인할 수 없다")
    void 리더는_범위_밖의_신청을_승인할_수_없다() throws Exception {
        MockHttpSession session = login("t-lead2@example.com", "테스트리더이");
        User target = user("t-pending1@example.com");   // 신청 조직은 TORG1

        // 버전 검사가 권한 검사보다 먼저라 버전을 정확히 넣어야 403 까지 도달한다
        mockMvc.perform(post("/api/users/" + target.getId() + "/approve")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approveBody(orgUnitId("TORG1"), target.getVersion()))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("리더는 자기 조직의 신청을 승인할 수 있다")
    void 리더는_자기_조직_신청을_승인할_수_있다() throws Exception {
        MockHttpSession session = login("t-lead1@example.com", "테스트리더일");
        User target = user("t-pending1@example.com");

        mockMvc.perform(post("/api/users/" + target.getId() + "/approve")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approveBody(orgUnitId("TORG1"), target.getVersion()))
                        .with(csrf()))
                .andExpect(status().isOk());

        assertThat(user("t-pending1@example.com").getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    // =====================================================
    // 영역 리더 범위
    //   validateApprover 는 요청한 영역 "전부"가 자기 범위 안이어야 통과시킨다.
    //   자기 영역 하나를 끼워 남의 영역까지 배정하는 것을 막기 위한 조건이다.
    // =====================================================

    @Test
    @DisplayName("영역 리더는 자기 영역만 포함하면 승인할 수 있다")
    void 영역_리더는_자기_영역만_포함하면_승인할_수_있다() throws Exception {
        MockHttpSession session = login("t-arealead@example.com", "테스트영역리더");
        User target = user("t-pending1@example.com");

        mockMvc.perform(post("/api/users/" + target.getId() + "/approve")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approveBody(orgUnitId("TORG1"), target.getVersion(),
                                areaId("TAREA1")))
                        .with(csrf()))
                .andExpect(status().isOk());

        assertThat(user("t-pending1@example.com").getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    @DisplayName("영역 리더는 남의 영역을 끼워 승인할 수 없다")
    void 영역_리더는_범위_밖_영역을_끼워_승인할_수_없다() throws Exception {
        MockHttpSession session = login("t-arealead@example.com", "테스트영역리더");
        User target = user("t-pending1@example.com");

        mockMvc.perform(post("/api/users/" + target.getId() + "/approve")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approveBody(orgUnitId("TORG1"), target.getVersion(),
                                areaId("TAREA1"), areaId("TAREA2")))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    // =====================================================
    // 중복 처리
    // =====================================================

    @Test
    @DisplayName("이미 승인된 사용자는 다시 승인할 수 없다")
    void 이미_승인된_사용자는_다시_승인할_수_없다() throws Exception {
        MockHttpSession session = login("t-admin@example.com", "테스트관리자");
        User target = user("t-active@example.com");     // ACTIVE 상태

        mockMvc.perform(post("/api/users/" + target.getId() + "/approve")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approveBody(orgUnitId("TORG1"), target.getVersion()))
                        .with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ALREADY_APPROVED"));
    }
}