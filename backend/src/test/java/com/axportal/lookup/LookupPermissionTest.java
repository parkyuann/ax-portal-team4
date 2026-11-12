package com.axportal.lookup;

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

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * LST01·LST02 접근 범위 테스트.
 * businessId 는 필터이지 권한이 아니라서(명세 1.1),
 * 값을 바꿔도 범위가 넓어지지 않는지 확인하는 것이 핵심이다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/lookup-fixture.sql")
@Transactional
class LookupPermissionTest {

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
    private String businessId(String code) {
        return String.valueOf(
                jdbc.queryForObject("SELECT id FROM businesses WHERE code = ?", Long.class, code));
    }

    // =====================================================
    // LST01 사업 목록
    // =====================================================

    @Test
    @DisplayName("관리자는 모든 활성 사업을 본다")
    void 관리자는_모든_사업을_본다() throws Exception {
        MockHttpSession session = login("l-admin@example.com", "조회관리자");

        mockMvc.perform(get("/api/businesses").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].code", hasItem("LBIZ1")))
                .andExpect(jsonPath("$.items[*].code", hasItem("LBIZ2")));
    }

    @Test
    @DisplayName("리더는 자기 범위의 사업만 본다")
    void 리더는_자기_사업만_본다() throws Exception {
        MockHttpSession session = login("l-lead@example.com", "조회리더");

        mockMvc.perform(get("/api/businesses").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].code", hasItem("LBIZ1")))
                .andExpect(jsonPath("$.items[*].code", not(hasItem("LBIZ2"))));
    }

    @Test
    @DisplayName("역할도 소속도 없는 사용자는 빈 목록을 받는다")
    void 역할_없는_사용자는_빈_목록을_받는다() throws Exception {
        MockHttpSession session = login("l-norole@example.com", "조회역할없음");

        // 오류가 아니다. 승인은 됐지만 역할 배정을 기다리는 상태다
        mockMvc.perform(get("/api/businesses").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    @DisplayName("승인 대기자는 사업 목록을 볼 수 없다")
    void 승인_대기자는_접근할_수_없다() throws Exception {
        MockHttpSession session = login("l-pending@example.com", "조회대기자");

        mockMvc.perform(get("/api/businesses").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("APPROVAL_REQUIRED"));
    }

    // =====================================================
    // LST02 분류 목록
    // =====================================================

    @Test
    @DisplayName("자기 사업의 조직 목록은 조회할 수 있다")
    void 자기_사업의_조직을_조회할_수_있다() throws Exception {
        MockHttpSession session = login("l-lead@example.com", "조회리더");

        mockMvc.perform(get("/api/lists/org-units")
                        .param("businessId", businessId("LBIZ1"))
                        .session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].code", hasItem("LORG1")))
                // AUTH09 와 달리 운영이 끝난 조직도 포함한다
                .andExpect(jsonPath("$.items[*].code", hasItem("LORG2")))
                .andExpect(jsonPath("$.items[*].isPublic", hasItem(true)));
    }

    @Test
    @DisplayName("다른 사업의 조직 목록은 조회할 수 없다")
    void 남의_사업_조직은_조회할_수_없다() throws Exception {
        MockHttpSession session = login("l-lead@example.com", "조회리더");

        mockMvc.perform(get("/api/lists/org-units")
                        .param("businessId", businessId("LBIZ2"))
                        .session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("영역 목록에는 교차 열람 허용 여부가 붙는다")
    void 영역_목록에_교차_열람_여부가_붙는다() throws Exception {
        MockHttpSession session = login("l-lead@example.com", "조회리더");

        mockMvc.perform(get("/api/lists/areas")
                        .param("businessId", businessId("LBIZ1"))
                        .session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].code", hasItem("LAREA1")))
                .andExpect(jsonPath("$.items[*].allowCrossAreaRead", hasItem(true)));
    }

    @Test
    @DisplayName("없는 분류를 요청하면 400 이다")
    void 없는_분류는_거부된다() throws Exception {
        MockHttpSession session = login("l-lead@example.com", "조회리더");

        mockMvc.perform(get("/api/lists/foo")
                        .param("businessId", businessId("LBIZ1"))
                        .session(session))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
    }

    @Test
    @DisplayName("businessId 를 빼면 400 이다")
    void businessId가_없으면_거부된다() throws Exception {
        MockHttpSession session = login("l-lead@example.com", "조회리더");

        // 핸들러가 없으면 마지막 Exception 핸들러가 잡아 500 이 나간다
        mockMvc.perform(get("/api/lists/org-units").session(session))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
    }

    @Test
    @DisplayName("active 를 지정하지 않으면 비활성 분류도 포함한다")
    void active_미지정() throws Exception {
        MockHttpSession session = login("l-admin@example.com", "조회관리자");
        String bizId = businessId("LBIZ1");

        mockMvc.perform(get("/api/lists/org-units")
                        .param("businessId", bizId)
                        .session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].code", hasItem("LORG1")))
                .andExpect(jsonPath("$.items[*].code", hasItem("LORG3")));
    }

    @Test
    @DisplayName("active=true 는 비활성 분류를 제외한다")
    void active_필터() throws Exception {
        MockHttpSession session = login("l-admin@example.com", "조회관리자");
        String bizId = businessId("LBIZ1");

        mockMvc.perform(get("/api/lists/org-units")
                        .param("businessId", bizId)
                        .param("active", "true")
                        .session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].code", hasItem("LORG1")))
                .andExpect(jsonPath("$.items[*].code", not(hasItem("LORG3"))));
    }

    @Test
    @DisplayName("businessId 가 숫자가 아니면 400 이다")
    void businessId_형식_오류() throws Exception {
        MockHttpSession session = login("l-admin@example.com", "조회관리자");

        mockMvc.perform(get("/api/lists/org-units")
                        .param("businessId", "abc")
                        .session(session))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
    }

    @Test
    @DisplayName("관리자는 비활성 사업의 분류도 조회할 수 있다")
    void 관리자는_비활성_사업을_조회한다() throws Exception {
        MockHttpSession session = login("l-admin@example.com", "조회관리자");

        // 되살리기 전에 안의 조직을 확인해야 하므로 관리자에게는 열어 둔다
        mockMvc.perform(get("/api/lists/org-units")
                        .param("businessId", businessId("LBIZ3"))
                        .session(session))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("관리자가 아니면 비활성 사업의 분류를 조회할 수 없다")
    void 리더는_비활성_사업을_조회할_수_없다() throws Exception {
        MockHttpSession session = login("l-lead@example.com", "조회리더");

        mockMvc.perform(get("/api/lists/org-units")
                        .param("businessId", businessId("LBIZ3"))
                        .session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }
}
