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
 * 가입 처리 권한 경계 테스트 (#31, #65).
 * 세션과 UserStatusFilter를 실제로 타야 의미가 있어 @SpringBootTest로 띄운다.
 * 조직·영역은 사전등록에서 온 배정 값이고 승인자가 고르지 않으므로, 요청의
 * orgUnitId·areaIds는 신청 값과 같게 보낸다.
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

    /** 픽스처 ID는 시퀀스에 따라 달라지므로 code로 찾는다. */
    private Long orgUnitId(String code) {
        return jdbc.queryForObject("SELECT id FROM org_units WHERE code = ?", Long.class, code);
    }

    private Long areaId(String code) {
        return jdbc.queryForObject("SELECT id FROM areas WHERE code = ?", Long.class, code);
    }

    private int applicationCount(String email) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM signup_applications
                 WHERE user_id = (SELECT id FROM users WHERE email = ?)""",
                Integer.class, email);
    }

    /** 거절은 사용자가 아니라 신청의 version을 쓴다. */
    private int applicationVersion(String email) {
        return jdbc.queryForObject("""
                SELECT version FROM signup_applications
                 WHERE user_id = (SELECT id FROM users WHERE email = ?)
                   AND status = 'PENDING'""",
                Integer.class, email);
    }

    private String approveBody(Long orgUnitId, int version, Long... areaIds) {
        return approveBodyWithRoles(orgUnitId, version, "", areaIds);
    }

    /** roles를 채워 보내는 경우. 역할 부여 규칙 검증에 쓴다. */
    private String approveBodyWithRoles(Long orgUnitId, int version, String rolesJson,
                                        Long... areaIds) {
        String areas = Arrays.stream(areaIds)
                .map(id -> "\"" + id + "\"")
                .collect(Collectors.joining(","));
        return """
                {"roles":[%s],"orgUnitId":"%d","areaIds":[%s],"version":%d}"""
                .formatted(rolesJson, orgUnitId, areas, version);
    }

    private String role(String role, String scopeType, Long scopeId) {
        String scope = scopeId == null ? "null" : "\"" + scopeId + "\"";
        return """
                {"role":"%s","scopeType":"%s","scopeId":%s}"""
                .formatted(role, scopeType, scope);
    }

    private String rejectBody(String reason, int version) {
        return """
                {"reason":"%s","version":%d}""".formatted(reason, version);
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
    @DisplayName("승인 대기자는 업무 API에 접근할 수 없다")
    void 승인_대기자는_업무_API에_접근할_수_없다() throws Exception {
        MockHttpSession session = login("t-pending1@example.com", "테스트대기1");
        User target = user("t-pending2@example.com");

        // UserStatusFilter가 컨트롤러 앞에서 막으므로 바디 내용은 영향이 없다
        mockMvc.perform(post("/api/users/" + target.getId() + "/approve")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approveBody(orgUnitId("TORG2"), target.getVersion(),
                                areaId("TAREA1")))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("APPROVAL_REQUIRED"));
    }

    // =====================================================
    // 최초 로그인의 가입 신청 자동 생성
    //   명세 0.7.0: 최초 로그인에서 가입 승인 요청을 자동 생성한다.
    //   데모에서는 users가 사전등록 명부를 겸하므로, 신청 행의 유무로
    //   "사전등록만 된 상태"와 "승인 대기"를 구별한다.
    // =====================================================

    @Test
    @DisplayName("승인 대기자가 처음 로그인하면 가입 신청이 생긴다")
    void 첫_로그인에_가입_신청이_생긴다() throws Exception {
        assertThat(applicationCount("t-pending3@example.com")).isZero();

        login("t-pending3@example.com", "테스트대기3");

        assertThat(applicationCount("t-pending3@example.com")).isEqualTo(1);
    }

    @Test
    @DisplayName("여러 번 로그인해도 가입 신청은 하나다")
    void 반복_로그인에도_신청은_하나다() throws Exception {
        login("t-pending3@example.com", "테스트대기3");
        login("t-pending3@example.com", "테스트대기3");
        login("t-pending3@example.com", "테스트대기3");

        assertThat(applicationCount("t-pending3@example.com")).isEqualTo(1);
    }

    // =====================================================
    // 조직 리더 범위
    // =====================================================

    @Test
    @DisplayName("리더는 자기 조직 밖의 신청을 승인할 수 없다")
    void 리더는_범위_밖의_신청을_승인할_수_없다() throws Exception {
        MockHttpSession session = login("t-lead2@example.com", "테스트리더2");
        User target = user("t-pending1@example.com");   // 신청 조직은 TORG1

        // 권한 검사가 상태·버전보다 먼저라 버전이 틀려도 403이다
        mockMvc.perform(post("/api/users/" + target.getId() + "/approve")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approveBody(orgUnitId("TORG1"), target.getVersion(),
                                areaId("TAREA1")))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("리더는 자기 조직의 신청을 승인할 수 있다")
    void 리더는_자기_조직_신청을_승인할_수_있다() throws Exception {
        MockHttpSession session = login("t-lead1@example.com", "테스트리더1");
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

    // =====================================================
    // 영역 리더 범위
    //   영역은 사전등록에서 온 배정 사실이다. 영역 리더는 배정 영역이 모두
    //   자기 담당 영역이고 소속 조직이 같은 신청만 처리할 수 있다.
    // =====================================================

    @Test
    @DisplayName("영역 리더는 배정 영역이 자기 영역이면 승인할 수 있다")
    void 영역_리더는_배정_영역이_자기_영역이면_승인할_수_있다() throws Exception {
        MockHttpSession session = login("t-arealead@example.com", "테스트영역리더");
        User target = user("t-pending1@example.com");   // TORG1 + TAREA1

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
    @DisplayName("영역 리더는 다른 영역 신청자를 승인할 수 없다")
    void 영역_리더는_다른_영역_신청자를_승인할_수_없다() throws Exception {
        MockHttpSession session = login("t-arealead@example.com", "테스트영역리더");
        User target = user("t-pending4@example.com");   // TORG1 이지만 TAREA2

        // 조직은 같아도 배정 영역이 내 담당이 아니면 처리할 수 없다
        mockMvc.perform(post("/api/users/" + target.getId() + "/approve")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approveBody(orgUnitId("TORG1"), target.getVersion(),
                                areaId("TAREA2")))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("영역 리더는 다른 조직 단위의 신청을 승인할 수 없다")
    void 영역_리더는_다른_조직_신청을_승인할_수_없다() throws Exception {
        MockHttpSession session = login("t-arealead@example.com", "테스트영역리더");
        User target = user("t-pending2@example.com");   // TAREA1 이지만 TORG2

        // t-arealead의 소속은 TORG1이다. 영역이 맞아도 조직이 다르면 못 한다 (#65)
        mockMvc.perform(post("/api/users/" + target.getId() + "/approve")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approveBody(orgUnitId("TORG2"), target.getVersion(),
                                areaId("TAREA1")))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    // =====================================================
    // 승인은 확인 행위
    // =====================================================

    @Test
    @DisplayName("요청 영역이 배정 영역과 다르면 422다")
    void 요청_영역이_배정과_다르면_거부한다() throws Exception {
        MockHttpSession session = login("t-admin@example.com", "테스트관리자");
        User target = user("t-pending1@example.com");   // 배정은 TAREA1

        // 승인자가 영역을 고를 수 없다. 화면이 오래된 값을 보고 있다는 뜻이다
        mockMvc.perform(post("/api/users/" + target.getId() + "/approve")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approveBody(orgUnitId("TORG1"), target.getVersion(),
                                areaId("TAREA2")))
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
    }

    // =====================================================
    // 역할 부여 범위
    //   운영 측 확인: 조직단위 1리더는 단위 1의 리더까지만 역할을 준다.
    // =====================================================

    @Test
    @DisplayName("조직 리더는 자기 조직의 리더를 만들 수 있다")
    void 조직_리더는_자기_조직_리더를_부여할_수_있다() throws Exception {
        MockHttpSession session = login("t-lead1@example.com", "테스트리더1");
        User target = user("t-pending1@example.com");
        Long torg1 = orgUnitId("TORG1");

        mockMvc.perform(post("/api/users/" + target.getId() + "/approve")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approveBodyWithRoles(torg1, target.getVersion(),
                                role("LEADER", "ORG_UNIT", torg1), areaId("TAREA1")))
                        .with(csrf()))
                .andExpect(status().isOk());

        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM user_roles
                 WHERE user_id = ? AND role = 'LEADER' AND scope_org_unit_id = ?""",
                Integer.class, target.getId(), torg1);
        assertThat(count).isEqualTo(1);
    }

    @Test
    @DisplayName("영역 리더는 리더 역할을 부여할 수 없다")
    void 영역_리더는_리더_역할을_부여할_수_없다() throws Exception {
        MockHttpSession session = login("t-arealead@example.com", "테스트영역리더");
        User target = user("t-pending1@example.com");
        Long torg1 = orgUnitId("TORG1");

        // 승인 자체는 영역 경로로 통과한다. 역할 부여에서 막혀야 한다
        mockMvc.perform(post("/api/users/" + target.getId() + "/approve")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approveBodyWithRoles(torg1, target.getVersion(),
                                role("LEADER", "ORG_UNIT", torg1), areaId("TAREA1")))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("리더는 관리자 역할을 부여할 수 없다")
    void 리더는_관리자_역할을_부여할_수_없다() throws Exception {
        MockHttpSession session = login("t-lead1@example.com", "테스트리더1");
        User target = user("t-pending1@example.com");

        mockMvc.perform(post("/api/users/" + target.getId() + "/approve")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approveBodyWithRoles(orgUnitId("TORG1"), target.getVersion(),
                                role("ADMIN", "GLOBAL", null), areaId("TAREA1")))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("리더는 영역 범위 리더를 만들 수 없다")
    void 리더는_영역_범위_리더를_부여할_수_없다() throws Exception {
        MockHttpSession session = login("t-lead1@example.com", "테스트리더1");
        User target = user("t-pending1@example.com");

        // 역할 범위를 영역으로 적어 영역 리더를 만드는 경로를 막는다
        mockMvc.perform(post("/api/users/" + target.getId() + "/approve")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approveBodyWithRoles(orgUnitId("TORG1"), target.getVersion(),
                                role("LEADER", "AREA", areaId("TAREA1")), areaId("TAREA1")))
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
    }

    // =====================================================
    // 거절
    //   승인과 같은 범위를 쓴다. 배정 영역이 있으므로 영역 리더도 판정할 수 있다.
    // =====================================================

    @Test
    @DisplayName("영역 리더는 자기 영역 신청자를 거절할 수 있다")
    void 영역_리더는_자기_영역_신청자를_거절할_수_있다() throws Exception {
        MockHttpSession session = login("t-arealead@example.com", "테스트영역리더");
        User target = user("t-pending1@example.com");

        mockMvc.perform(post("/api/users/" + target.getId() + "/reject")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rejectBody("확인되지 않은 신청입니다",
                                applicationVersion("t-pending1@example.com")))
                        .with(csrf()))
                .andExpect(status().isOk());

        assertThat(user("t-pending1@example.com").getStatus()).isEqualTo(UserStatus.REJECTED);
    }

    @Test
    @DisplayName("영역 리더는 다른 영역 신청자를 거절할 수 없다")
    void 영역_리더는_다른_영역_신청자를_거절할_수_없다() throws Exception {
        MockHttpSession session = login("t-arealead@example.com", "테스트영역리더");
        User target = user("t-pending4@example.com");   // TAREA2

        mockMvc.perform(post("/api/users/" + target.getId() + "/reject")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rejectBody("범위 밖 요청",
                                applicationVersion("t-pending4@example.com")))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    // =====================================================
    // 중복 처리와 검사 순서
    //   권한을 상태·버전보다 먼저 본다.
    //   뒤에 두면 권한 없는 사람이 응답 코드로 남의 승인 상태를 알아낼 수 있다.
    // =====================================================

    @Test
    @DisplayName("이미 승인된 사용자는 다시 승인할 수 없다")
    void 이미_승인된_사용자는_다시_승인할_수_없다() throws Exception {
        MockHttpSession session = login("t-admin@example.com", "테스트관리자");
        User target = user("t-active@example.com");     // ACTIVE 상태

        mockMvc.perform(post("/api/users/" + target.getId() + "/approve")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approveBody(orgUnitId("TORG1"), target.getVersion(),
                                areaId("TAREA1")))
                        .with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ALREADY_APPROVED"));
    }

    @Test
    @DisplayName("관리자는 어느 조직의 신청이든 승인할 수 있다")
    void 관리자는_어느_조직이든_승인할_수_있다() throws Exception {
        MockHttpSession session = login("t-admin@example.com", "테스트관리자");
        User target = user("t-pending2@example.com");   // TORG2. 관리자는 소속이 없다

        mockMvc.perform(post("/api/users/" + target.getId() + "/approve")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approveBody(orgUnitId("TORG2"), target.getVersion(),
                                areaId("TAREA1")))
                        .with(csrf()))
                .andExpect(status().isOk());

        assertThat(user("t-pending2@example.com").getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    @DisplayName("권한 없는 사람에게는 이미 승인된 사용자도 403이다")
    void 권한_없는_사람은_승인_상태를_알_수_없다() throws Exception {
        MockHttpSession session = login("t-lead2@example.com", "테스트리더2");
        User target = user("t-active@example.com");     // ACTIVE, 신청 조직은 TORG1

        // 관리자가 같은 요청을 보내면 409 ALREADY_APPROVED가 나온다.
        // 범위 밖 리더에게 409를 주면 그것만으로 승인 여부가 드러난다
        mockMvc.perform(post("/api/users/" + target.getId() + "/approve")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(approveBody(orgUnitId("TORG1"), target.getVersion(),
                                areaId("TAREA1")))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }
}