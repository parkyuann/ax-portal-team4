package com.axportal.lookup;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * LST03~LST06 쓰기 권한과 입력 검증 테스트.
 *
 * 세 가지를 확인한다.
 *   1. 관리자가 아니면 못 쓴다
 *   2. 누락된 필드는 유지된다 (조용히 덮어쓰지 않는다)
 *   3. 해당 없는 kind 의 필드는 조용히 버리지 않고 거부한다
 *
 * 2번과 3번은 틀려도 응답이 성공으로 보이는 종류라 테스트가 없으면 찾기 어렵다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/lookup-fixture.sql")
@Transactional
class LookupAdminPermissionTest {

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

    /** 픽스처 ID 는 시퀀스에 따라 달라지므로 code 로 찾는다. */
    private String idOf(String table, String code) {
        return String.valueOf(jdbc.queryForObject(
                "SELECT id FROM " + table + " WHERE code = ?", Long.class, code));
    }

    private int versionOf(String table, String code) {
        return jdbc.queryForObject(
                "SELECT version FROM " + table + " WHERE code = ?", Integer.class, code);
    }

    // =====================================================
    // LST03 사업 등록
    // =====================================================

    @Test
    @DisplayName("LST03 관리자가 아니면 사업을 만들 수 없다")
    void 리더는_사업을_만들_수_없다() throws Exception {
        MockHttpSession session = login("l-lead@example.com", "조회리더");

        mockMvc.perform(post("/api/admin/businesses")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"LBIZX","name":"리더가 만든 사업"}""")
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("LST03 active·order 를 생략하면 true·0 이 들어간다")
    void 사업_생성_기본값() throws Exception {
        MockHttpSession session = login("l-admin@example.com", "조회관리자");

        mockMvc.perform(post("/api/admin/businesses")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"LBIZ7","name":"새 사업"}""")
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("LBIZ7"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.order").value(0));
    }

    @Test
    @DisplayName("LST03 이미 쓰는 code 는 422 DUPLICATE 다")
    void 사업_코드_중복() throws Exception {
        MockHttpSession session = login("l-admin@example.com", "조회관리자");

        // 제약 위반이 트랜잭션을 중단시키므로 이 호출 뒤에는 DB 조회를 하지 않는다.
        mockMvc.perform(post("/api/admin/businesses")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"LBIZ1","name":"중복 코드"}""")
                        .with(csrf()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.fields[0].field").value("code"))
                .andExpect(jsonPath("$.error.fields[0].code").value("DUPLICATE"));
    }

    // =====================================================
    // LST04 사업 수정
    // =====================================================

    @Test
    @DisplayName("LST04 낡은 version 은 409 VERSION_CONFLICT 다")
    void 사업_수정_버전_충돌() throws Exception {
        MockHttpSession session = login("l-admin@example.com", "조회관리자");
        String id = idOf("businesses", "LBIZ1");
        int stale = versionOf("businesses", "LBIZ1") + 5;

        mockMvc.perform(patch("/api/admin/businesses/" + id)
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"바뀐 이름","version":%d}""".formatted(stale))
                        .with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("VERSION_CONFLICT"));
    }

    @Test
    @DisplayName("LST04 name 만 보내면 active·order 는 유지된다")
    void 사업_수정_누락_필드_유지() throws Exception {
        MockHttpSession session = login("l-admin@example.com", "조회관리자");
        String id = idOf("businesses", "LBIZ1");
        int version = versionOf("businesses", "LBIZ1");

        mockMvc.perform(patch("/api/admin/businesses/" + id)
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"이름만 바꿈","version":%d}""".formatted(version))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("이름만 바꿈"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.order").value(1));

        // DB 에서도 확인한다. 응답만 보면 엔티티가 실제로 저장됐는지 알 수 없다.
        assertTrue(jdbc.queryForObject(
                "SELECT active FROM businesses WHERE code = 'LBIZ1'", Boolean.class));
        assertEquals(1, jdbc.queryForObject(
                "SELECT display_order FROM businesses WHERE code = 'LBIZ1'", Integer.class));
    }

    // =====================================================
    // LST05 분류 등록
    // =====================================================

    @Test
    @DisplayName("LST05 조직 단위를 isPublic 과 함께 만든다")
    void 조직_생성() throws Exception {
        MockHttpSession session = login("l-admin@example.com", "조회관리자");
        String bizId = idOf("businesses", "LBIZ1");

        mockMvc.perform(post("/api/admin/lists/org-units")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessId":"%s","code":"LORG7","name":"새 조직","isPublic":true}"""
                                .formatted(bizId))
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("LORG7"))
                .andExpect(jsonPath("$.businessId").value(bizId))
                .andExpect(jsonPath("$.isPublic").value(true))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    @DisplayName("LST05 문서 종류에 isPublic 을 보내면 422 NOT_APPLICABLE 이다")
    void 문서종류에_isPublic() throws Exception {
        MockHttpSession session = login("l-admin@example.com", "조회관리자");
        String bizId = idOf("businesses", "LBIZ1");

        mockMvc.perform(post("/api/admin/lists/document-types")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessId":"%s","code":"LDT7","name":"새 종류","isPublic":true}"""
                                .formatted(bizId))
                        .with(csrf()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.fields[0].field").value("isPublic"))
                .andExpect(jsonPath("$.error.fields[0].code").value("NOT_APPLICABLE"));
    }

    @Test
    @DisplayName("LST05 영역에 isPublic 을 보내면 422 NOT_APPLICABLE 이다")
    void 영역에_isPublic() throws Exception {
        MockHttpSession session = login("l-admin@example.com", "조회관리자");
        String bizId = idOf("businesses", "LBIZ1");

        mockMvc.perform(post("/api/admin/lists/areas")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessId":"%s","code":"LAREA7","name":"새 영역","isPublic":true}"""
                                .formatted(bizId))
                        .with(csrf()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.fields[0].field").value("isPublic"));
    }

    @Test
    @DisplayName("LST05 잘못된 kind 는 400 INVALID_QUERY 다")
    void 잘못된_kind() throws Exception {
        MockHttpSession session = login("l-admin@example.com", "조회관리자");
        String bizId = idOf("businesses", "LBIZ1");

        mockMvc.perform(post("/api/admin/lists/not-a-kind")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessId":"%s","code":"X1","name":"무엇"}""".formatted(bizId))
                        .with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
    }

    @Test
    @DisplayName("LST05 잘못된 kind 는 필드 오류보다 먼저 판정한다")
    void 잘못된_kind가_먼저() throws Exception {
        MockHttpSession session = login("l-admin@example.com", "조회관리자");
        String bizId = idOf("businesses", "LBIZ1");

        // isPublic 도 함께 보냈지만 kind 가 잘못된 것이 먼저다.
        // 순서가 뒤집히면 경로 문제를 필드 문제로 보고하게 된다.
        mockMvc.perform(post("/api/admin/lists/not-a-kind")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessId":"%s","code":"X2","name":"무엇","isPublic":true}"""
                                .formatted(bizId))
                        .with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
    }

    @Test
    @DisplayName("LST05 비활성 사업 아래에는 만들 수 없다")
    void 비활성_사업_아래_생성() throws Exception {
        MockHttpSession session = login("l-admin@example.com", "조회관리자");
        String inactiveBizId = idOf("businesses", "LBIZ3");

        mockMvc.perform(post("/api/admin/lists/org-units")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessId":"%s","code":"LORG8","name":"끝난 사업의 조직"}"""
                                .formatted(inactiveBizId))
                        .with(csrf()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.fields[0].field").value("businessId"));
    }

    @Test
    @DisplayName("LST05 관리자가 아니면 분류를 만들 수 없다")
    void 리더는_분류를_만들_수_없다() throws Exception {
        MockHttpSession session = login("l-lead@example.com", "조회리더");
        String bizId = idOf("businesses", "LBIZ1");

        mockMvc.perform(post("/api/admin/lists/org-units")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessId":"%s","code":"LORG6","name":"리더가 만든 조직"}"""
                                .formatted(bizId))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    // =====================================================
    // LST06 분류 수정
    // =====================================================

    @Test
    @DisplayName("LST06 조직의 isPublic 을 바꾸고 나머지는 유지한다")
    void 조직_수정() throws Exception {
        MockHttpSession session = login("l-admin@example.com", "조회관리자");
        String id = idOf("org_units", "LORG1");
        int version = versionOf("org_units", "LORG1");

        mockMvc.perform(patch("/api/admin/lists/org-units/" + id)
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"isPublic":true,"version":%d}""".formatted(version))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPublic").value(true))
                .andExpect(jsonPath("$.name").value("조회 조직 1"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.order").value(1));
    }

    @Test
    @DisplayName("LST06 영역에 isPublic 을 보내면 422 NOT_APPLICABLE 이다")
    void 영역_수정에_isPublic() throws Exception {
        MockHttpSession session = login("l-admin@example.com", "조회관리자");
        String id = idOf("areas", "LAREA1");
        int version = versionOf("areas", "LAREA1");

        mockMvc.perform(patch("/api/admin/lists/areas/" + id)
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"isPublic":true,"version":%d}""".formatted(version))
                        .with(csrf()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.fields[0].field").value("isPublic"));
    }

    @Test
    @DisplayName("CSRF 토큰이 없으면 쓰기가 거부된다")
    void CSRF_없는_쓰기() throws Exception {
        MockHttpSession session = login("l-admin@example.com", "조회관리자");

        // 다른 테스트는 전부 .with(csrf()) 를 붙인다.
        // CSRF 가 꺼져 있어도 그 테스트들은 통과하므로 이 하나가 필요하다.
        mockMvc.perform(post("/api/admin/businesses")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"LBIZ9","name":"CSRF 없음"}"""))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("세션이 없으면 401 이다")
    void 미인증_쓰기() throws Exception {
        mockMvc.perform(post("/api/admin/businesses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"LBIZ9","name":"세션 없음"}""")
                        .with(csrf()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("분류를 수정하면 감사 로그가 남는다")
    void 수정하면_감사_로그가_남는다() throws Exception {
        MockHttpSession session = login("l-admin@example.com", "조회관리자");
        String id = idOf("org_units", "LORG1");
        int version = versionOf("org_units", "LORG1");

        mockMvc.perform(patch("/api/admin/lists/org-units/" + id)
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"isPublic":true,"version":%d}""".formatted(version))
                        .with(csrf()))
                .andExpect(status().isOk());

        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM audit_logs
                WHERE action = 'LOOKUP_UPDATE' AND target_type = 'ORG_UNIT' AND target_id = ?
                """, Integer.class, id);
        assertEquals(1, count);
    }
}
