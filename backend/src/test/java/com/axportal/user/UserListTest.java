package com.axportal.user;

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
 * USR01 사용자 목록 테스트.
 * 조회 범위를 가입 처리 범위와 같게 맞췄는지 확인한다.
 *
 * 픽스처의 사용자 아홉 명
 *   t-admin       ACTIVE   조직 없음
 *   t-lead1       ACTIVE   TORG1            조직1 리더
 *   t-lead2       ACTIVE   TORG2            조직2 리더
 *   t-arealead    ACTIVE   TORG1            영역1 리더. 배정 영역 없음
 *   t-pending1    PENDING  TORG1 + TAREA1
 *   t-pending2    PENDING  TORG2 + TAREA1
 *   t-pending3    PENDING  TORG1 + TAREA1
 *   t-pending4    PENDING  TORG1 + TAREA2
 *   t-rejected    REJECTED TORG1 + TAREA1   거절된 사람
 *   t-active      ACTIVE   TORG1 + TAREA1   담당자
 *
 * 테스트가 개발 DB를 그대로 쓰고 거기에 시드가 들어 있어, 전체 건수를 세는
 * 테스트는 q=t- 로 걸러 픽스처 사용자만 집계한다. 픽스처 이메일만 t- 로 시작한다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class UserListTest {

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

    private Long orgUnitId(String code) {
        return jdbc.queryForObject("SELECT id FROM org_units WHERE code = ?", Long.class, code);
    }

    private Long areaId(String code) {
        return jdbc.queryForObject("SELECT id FROM areas WHERE code = ?", Long.class, code);
    }

    private Long userId(String email) {
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    // =====================================================
    // 조회 범위
    // =====================================================

    @Test
    @DisplayName("관리자는 전체 사용자를 본다")
    void 관리자는_전체를_본다() throws Exception {
        MockHttpSession session = login("t-admin@example.com", "테스트관리자");

        mockMvc.perform(get("/api/users").session(session).param("q", "t-"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(10))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(20));
    }

    @Test
    @DisplayName("조직 리더는 자기 조직 사용자만 본다")
    void 조직_리더는_자기_조직만_본다() throws Exception {
        MockHttpSession session = login("t-lead1@example.com", "테스트리더1");

        // TORG1 소속 일곱 명: lead1, arealead, pending1, pending3, pending4,
        // rejected, active
        mockMvc.perform(get("/api/users").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(7));
    }

    @Test
    @DisplayName("영역 리더는 자기 조직이면서 배정 영역이 자기 담당인 사용자만 본다")
    void 영역_리더는_자기_영역만_본다() throws Exception {
        MockHttpSession session = login("t-arealead@example.com", "테스트영역리더");

        // 소속 TORG1 이고 배정 영역이 TAREA1 뿐인 네 명:
        //   pending1, pending3, rejected, active
        // pending4 는 TAREA2 라 빠지고, 배정 영역이 없는 lead1·arealead 도 빠진다
        mockMvc.perform(get("/api/users").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4));
    }

    @Test
    @DisplayName("리더가 아니면 목록을 볼 수 없다")
    void 담당자는_목록을_볼_수_없다() throws Exception {
        MockHttpSession session = login("t-active@example.com", "테스트활성1");

        mockMvc.perform(get("/api/users").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    // =====================================================
    // 필터
    // =====================================================

    @Test
    @DisplayName("status로 거를 수 있다")
    void status로_거른다() throws Exception {
        MockHttpSession session = login("t-admin@example.com", "테스트관리자");

        mockMvc.perform(get("/api/users").session(session)
                        .param("status", "PENDING").param("q", "t-"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4));
    }

    @Test
    @DisplayName("q로 이름을 부분 검색한다")
    void q로_이름을_검색한다() throws Exception {
        MockHttpSession session = login("t-admin@example.com", "테스트관리자");

        mockMvc.perform(get("/api/users").session(session).param("q", "영역리더"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].name").value("테스트영역리더"));
    }

    @Test
    @DisplayName("areaId로 거를 수 있다")
    void areaId로_거른다() throws Exception {
        MockHttpSession session = login("t-admin@example.com", "테스트관리자");

        // TAREA1 배정: pending1, pending2, pending3, rejected, active
        mockMvc.perform(get("/api/users").session(session)
                        .param("areaId", String.valueOf(areaId("TAREA1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(5));
    }

    @Test
    @DisplayName("범위 밖 조직을 요청하면 403이 아니라 빈 목록이다")
    void 범위_밖_조직은_빈_목록이다() throws Exception {
        MockHttpSession session = login("t-lead1@example.com", "테스트리더1");

        // 남의 조직이 있는지 없는지를 응답 코드로 알 수 없게 한다
        mockMvc.perform(get("/api/users").session(session)
                        .param("orgUnitId", String.valueOf(orgUnitId("TORG2"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.items").isEmpty());
    }

    // =====================================================
    // 페이지·응답 모양
    // =====================================================

    @Test
    @DisplayName("page는 1부터 세고 size를 넘기면 나눠 담는다")
    void 페이지를_나눠_담는다() throws Exception {
        MockHttpSession session = login("t-admin@example.com", "테스트관리자");

        mockMvc.perform(get("/api/users").session(session)
                        .param("q", "t-").param("page", "2").param("size", "4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(4))
                .andExpect(jsonPath("$.totalElements").value(10))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.items.length()").value(4));
    }

    @Test
    @DisplayName("잘못된 status 값은 400이다")
    void 잘못된_status는_거부한다() throws Exception {
        MockHttpSession session = login("t-admin@example.com", "테스트관리자");

        // 쿼리 파라미터 문제는 400 INVALID_QUERY 다. 본문 문제의 422 와 구별한다
        mockMvc.perform(get("/api/users").session(session).param("status", "FOO"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"))
                .andExpect(jsonPath("$.error.fields[0].field").value("status"));
    }

    @Test
    @DisplayName("숫자가 아닌 page는 400이다")
    void 숫자가_아닌_page는_거부한다() throws Exception {
        MockHttpSession session = login("t-admin@example.com", "테스트관리자");

        mockMvc.perform(get("/api/users").session(session).param("page", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
    }

    @Test
    @DisplayName("size가 100을 넘으면 400이다")
    void size_상한을_넘기면_거부한다() throws Exception {
        MockHttpSession session = login("t-admin@example.com", "테스트관리자");

        mockMvc.perform(get("/api/users").session(session).param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
    }

    // =====================================================
    // USR02 상세
    //   목록과 같은 범위로 검사한다. 범위 밖은 403이 아니라 404다.
    //   403을 주면 그 id가 존재한다는 사실이 드러난다.
    // =====================================================

    @Test
    @DisplayName("조직 리더는 자기 조직 사용자의 상세를 본다")
    void 조직_리더는_자기_조직_상세를_본다() throws Exception {
        MockHttpSession session = login("t-lead1@example.com", "테스트리더1");
        Long targetId = userId("t-pending1@example.com");

        mockMvc.perform(get("/api/users/" + targetId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("t-pending1@example.com"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.areaIds[0]").value(String.valueOf(areaId("TAREA1"))));
    }

    @Test
    @DisplayName("범위 밖 사용자의 상세는 404다")
    void 범위_밖_사용자_상세는_404다() throws Exception {
        MockHttpSession session = login("t-lead2@example.com", "테스트리더2");
        Long targetId = userId("t-pending1@example.com");   // TORG1 소속

        mockMvc.perform(get("/api/users/" + targetId).session(session))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("영역 리더는 다른 영역 사용자의 상세를 볼 수 없다")
    void 영역_리더는_다른_영역_상세를_볼_수_없다() throws Exception {
        MockHttpSession session = login("t-arealead@example.com", "테스트영역리더");

        // 같은 조직이지만 배정 영역이 TAREA2 라 범위 밖이다
        mockMvc.perform(get("/api/users/" + userId("t-pending4@example.com")).session(session))
                .andExpect(status().isNotFound());

        // 같은 조직이고 배정 영역도 TAREA1 이면 보인다
        mockMvc.perform(get("/api/users/" + userId("t-pending1@example.com")).session(session))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("없는 id도 404다")
    void 없는_id도_404다() throws Exception {
        MockHttpSession session = login("t-admin@example.com", "테스트관리자");

        // 범위 밖과 같은 응답이라 존재 여부를 구별할 수 없다
        mockMvc.perform(get("/api/users/99999999").session(session))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("대기자도 배정 영역을 함께 돌려준다")
    void 대기자의_배정_영역을_내려준다() throws Exception {
        MockHttpSession session = login("t-admin@example.com", "테스트관리자");

        mockMvc.perform(get("/api/users").session(session)
                        .param("q", "t-pending4@example.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].status").value("PENDING"))
                .andExpect(jsonPath("$.items[0].roles").isEmpty())
                .andExpect(jsonPath("$.items[0].areaIds[0]")
                        .value(String.valueOf(areaId("TAREA2"))));
    }
}