package com.axportal.template;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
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
 * TPL01~TPL04 템플릿 관리.
 *
 * 픽스처에 템플릿 행이 없어 API로 만들어 쓴다. 시드를 늘리면 다른 목록
 * 테스트의 기대값이 흔들린다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class TemplateAdminTest {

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

    private MockHttpSession loginAsAdmin() throws Exception {
        return login("t-admin@example.com", "테스트관리자");
    }

    private MockHttpSession loginAsLeader() throws Exception {
        return login("t-lead1@example.com", "테스트리더1");
    }

    private Long businessId(String code) {
        return jdbc.queryForObject("SELECT id FROM businesses WHERE code = ?", Long.class, code);
    }

    private Long areaId(String code) {
        return jdbc.queryForObject("SELECT id FROM areas WHERE code = ?", Long.class, code);
    }

    private String writeBody(String key, String name, Long areaId, String extra) {
        return """
                {"businessId":"%d","key":"%s","name":"%s","stage":"등록",
                 "areaId":"%d","tags":["세금"],"base":"START","offset":3,
                 "performer":"교육팀"%s}"""
                .formatted(businessId("TBIZ"), key, name, areaId, extra);
    }

    /** 수정 테스트가 쓰는 값만 담는다. */
    private record Created(String id, int version) {
    }

    /** 템플릿을 하나 만들고 id와 version을 돌려준다. */
    private Created create(MockHttpSession session, String key, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/admin/templates")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(writeBody(key, name, areaId("TAREA1"), ""))
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andReturn();

        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        return new Created(JsonPath.read(body, "$.id"), JsonPath.read(body, "$.version"));
    }

    // =====================================================
    // TPL03 등록
    // =====================================================

    @Test
    @DisplayName("관리자는 템플릿을 만든다")
    void 템플릿을_만든다() throws Exception {
        MockHttpSession session = loginAsAdmin();

        mockMvc.perform(post("/api/admin/templates")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(writeBody("TPL-A", "수강생 등록", areaId("TAREA1"), ""))
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.key").value("TPL-A"))
                .andExpect(jsonPath("$.base").value("START"))
                .andExpect(jsonPath("$.offset").value(3))
                .andExpect(jsonPath("$.tags[0]").value("세금"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.offsetLong").doesNotExist());
    }

    @Test
    @DisplayName("같은 사업에 같은 키는 422다")
    void 중복_키는_거부한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        create(session, "TPL-A", "수강생 등록");

        mockMvc.perform(post("/api/admin/templates")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(writeBody("TPL-A", "다른 이름", areaId("TAREA1"), ""))
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("DUPLICATE"));
    }

    @Test
    @DisplayName("키는 대문자로 맞춰 저장한다")
    void 키를_대문자로_맞춘다() throws Exception {
        MockHttpSession session = loginAsAdmin();

        mockMvc.perform(post("/api/admin/templates")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(writeBody("tpl-a", "수강생 등록", areaId("TAREA1"), ""))
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.key").value("TPL-A"));

        // 대소문자만 다른 키는 같은 키로 본다
        mockMvc.perform(post("/api/admin/templates")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(writeBody("TPL-A", "다른 이름", areaId("TAREA1"), ""))
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("DUPLICATE"));
    }

    @Test
    @DisplayName("정의되지 않은 base 값은 422다")
    void 잘못된_기준은_거부한다() throws Exception {
        MockHttpSession session = loginAsAdmin();

        mockMvc.perform(post("/api/admin/templates")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessId":"%d","key":"TPL-X","name":"이름","stage":"등록",
                                 "areaId":"%d","tags":[],"base":"WEEKLY","offset":0}"""
                                .formatted(businessId("TBIZ"), areaId("TAREA1")))
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    @DisplayName("내려둔 영역에는 만들 수 없다")
    void 비활성_영역은_거부한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        // 픽스처를 고치지 않고 이 테스트 안에서만 내린다. 끝나면 되돌아간다
        jdbc.update("UPDATE areas SET active = false WHERE code = 'TAREA1'");

        mockMvc.perform(post("/api/admin/templates")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(writeBody("TPL-A", "수강생 등록", areaId("TAREA1"), ""))
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("INACTIVE"));
    }

    @Test
    @DisplayName("없는 문서를 붙이면 422다")
    void 없는_문서는_거부한다() throws Exception {
        MockHttpSession session = loginAsAdmin();

        // documents에 엔티티가 없어 FK가 잡는다. 키 중복으로 잘못 보고하지 않는지 본다
        mockMvc.perform(post("/api/admin/templates")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(writeBody("TPL-A", "수강생 등록", areaId("TAREA1"),
                                ",\"documentId\":\"999999\""))
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("documentId"));
    }

    // =====================================================
    // TPL01·TPL02 조회
    // =====================================================

    @Test
    @DisplayName("목록은 키와 이름으로 검색된다")
    void 키워드로_검색한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        create(session, "TPL-A", "수강생 등록");
        create(session, "TPL-B", "교재 발송");

        mockMvc.perform(get("/api/admin/templates")
                        .session(session)
                        .param("businessId", String.valueOf(businessId("TBIZ")))
                        .param("q", "교재"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].key").value("TPL-B"));
    }

    @Test
    @DisplayName("q 없이 목록을 부른다")
    void q_없이_목록을_부른다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        create(session, "TPL-A", "수강생 등록");

        // q가 null일 때 파라미터 타입이 정해지지 않아 500이 나던 자리다.
        // 다른 테스트가 먼저 q를 넘기면 가려지므로 q만 빼고 부르는 경우를 따로 둔다
        mockMvc.perform(get("/api/admin/templates")
                        .session(session)
                        .param("businessId", String.valueOf(businessId("TBIZ"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].name").value("수강생 등록"));
    }

    @Test
    @DisplayName("active만 주고 q를 빼도 목록이 나온다")
    void active만_줘도_목록이_나온다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        create(session, "TPL-A", "수강생 등록");

        mockMvc.perform(get("/api/admin/templates")
                        .session(session)
                        .param("businessId", String.valueOf(businessId("TBIZ")))
                        .param("active", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].name").value("수강생 등록"));
    }

    @Test
    @DisplayName("active로 거를 수 있다")
    void 활성_여부로_거른다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        Created created = create(session, "TPL-A", "수강생 등록");

        mockMvc.perform(patch("/api/admin/templates/" + created.id())
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"active":false,"version":%d}""".formatted(created.version()))
                        .with(csrf()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/templates")
                        .session(session)
                        .param("businessId", String.valueOf(businessId("TBIZ")))
                        .param("active", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    @DisplayName("size가 100을 넘으면 400이다")
    void 너무_큰_size는_거부한다() throws Exception {
        MockHttpSession session = loginAsAdmin();

        mockMvc.perform(get("/api/admin/templates")
                        .session(session)
                        .param("businessId", String.valueOf(businessId("TBIZ")))
                        .param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_QUERY"));
    }

    @Test
    @DisplayName("없는 템플릿은 404다")
    void 없는_템플릿은_404다() throws Exception {
        MockHttpSession session = loginAsAdmin();

        mockMvc.perform(get("/api/admin/templates/999999").session(session))
                .andExpect(status().isNotFound());
    }

    // =====================================================
    // TPL04 수정
    // =====================================================

    @Test
    @DisplayName("이름만 보내면 담당자는 그대로다")
    void 보내지_않은_필드는_유지된다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        Created created = create(session, "TPL-A", "수강생 등록");

        mockMvc.perform(patch("/api/admin/templates/" + created.id())
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"수강생 등록 확인","version":%d}"""
                                .formatted(created.version()))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("수강생 등록 확인"))
                .andExpect(jsonPath("$.performer").value("교육팀"));
    }

    @Test
    @DisplayName("performer에 null을 보내면 해제된다")
    void 널을_보내면_담당자를_지운다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        Created created = create(session, "TPL-A", "수강생 등록");

        // 안 보낸 것과 null을 보낸 것이 다른 뜻이다
        mockMvc.perform(patch("/api/admin/templates/" + created.id())
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"performer":null,"version":%d}"""
                                .formatted(created.version()))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.performer").doesNotExist());
    }

    @Test
    @DisplayName("영역이 내려가도 같은 영역을 다시 보내면 수정된다")
    void 같은_영역은_비활성이어도_통과한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        Created created = create(session, "TPL-A", "수강생 등록");
        // 영역을 내린 뒤 그 아래 템플릿을 정리하는 순서다. 수정 폼이 기존 areaId를
        // 함께 보내도 막히지 않아야 한다
        jdbc.update("UPDATE areas SET active = false WHERE code = 'TAREA1'");

        mockMvc.perform(patch("/api/admin/templates/" + created.id())
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"areaId":"%d","active":false,"version":%d}"""
                                .formatted(areaId("TAREA1"), created.version()))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    @DisplayName("공백만 보낸 이름은 422다")
    void 공백만_보낸_이름은_422다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        Created created = create(session, "TPL-A", "수강생 등록");

        mockMvc.perform(patch("/api/admin/templates/" + created.id())
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"   ","version":%d}""".formatted(created.version()))
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("name"));
    }

    @Test
    @DisplayName("version이 다르면 409다")
    void 버전이_다르면_거부한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        Created created = create(session, "TPL-A", "수강생 등록");

        mockMvc.perform(patch("/api/admin/templates/" + created.id())
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"새 이름","version":%d}"""
                                .formatted(created.version() + 1))
                        .with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("VERSION_CONFLICT"));
    }

    @Test
    @DisplayName("다른 사업의 영역으로는 바꿀 수 없다")
    void 남의_사업_영역은_거부한다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        Created created = create(session, "TPL-A", "수강생 등록");

        // 픽스처에 사업이 하나뿐이라 없는 영역 id로 대신 확인한다.
        // FK만 믿으면 500이 되는 자리다
        mockMvc.perform(patch("/api/admin/templates/" + created.id())
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"areaId":"999999","version":%d}"""
                                .formatted(created.version()))
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("areaId"));
    }

    // =====================================================
    // 권한
    //
    // 네 개 모두 관리자 전용이다. 경로가 /api/admin으로 시작하지만
    // SecurityConfig는 anyRequest().authenticated()만 걸어 접두사로 걸러내지
    // 않으므로, 서비스의 adminGuard가 실제로 도는지 네 개를 각각 확인한다.
    // =====================================================

    @Test
    @DisplayName("관리자가 아니면 만들 수 없다")
    void 리더는_만들_수_없다() throws Exception {
        MockHttpSession session = loginAsLeader();

        mockMvc.perform(post("/api/admin/templates")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(writeBody("TPL-A", "수강생 등록", areaId("TAREA1"), ""))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("관리자가 아니면 목록을 볼 수 없다")
    void 리더는_목록을_볼_수_없다() throws Exception {
        MockHttpSession session = loginAsLeader();

        mockMvc.perform(get("/api/admin/templates")
                        .session(session)
                        .param("businessId", String.valueOf(businessId("TBIZ"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("관리자가 아니면 상세를 볼 수 없다")
    void 리더는_상세를_볼_수_없다() throws Exception {
        Created created = create(loginAsAdmin(), "TPL-A", "수강생 등록");
        MockHttpSession leader = loginAsLeader();

        mockMvc.perform(get("/api/admin/templates/" + created.id()).session(leader))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("관리자가 아니면 수정할 수 없다")
    void 리더는_수정할_수_없다() throws Exception {
        Created created = create(loginAsAdmin(), "TPL-A", "수강생 등록");
        MockHttpSession leader = loginAsLeader();

        mockMvc.perform(patch("/api/admin/templates/" + created.id())
                        .session(leader)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"새 이름","version":%d}"""
                                .formatted(created.version()))
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }
}