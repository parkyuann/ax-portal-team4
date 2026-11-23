package com.axportal.document;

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
 * DOC01 목록과 DOC02 상세.
 *
 * 문서에는 조직도 영역도 없어 사업 하나로만 갈린다. 그래서 과정처럼 역할별 범위를
 * 보지 않고 사업 접근과 비활성 처리만 본다.
 *
 * 픽스처에 문서 종류가 없어 테스트마다 직접 넣는다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class DocumentQueryTest {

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

    private MockHttpSession assignee() throws Exception {
        return login("t-active@example.com", "테스트활성1");
    }

    /** 가입 승인을 기다리는 사람. 로그인은 되지만 업무 API는 막힌다(명세 1.2). */
    private MockHttpSession pending() throws Exception {
        return login("t-pending1@example.com", "테스트대기1");
    }

    private Long idOf(String table, String code) {
        return jdbc.queryForObject("SELECT id FROM " + table + " WHERE code = ?", Long.class, code);
    }

    /**
     * 사업 안에서 찾는다. 유일 제약이 (business_id, code)라 코드만으로는 한 행이 아니다.
     * dev-seed가 다른 사업에 같은 코드의 문서 종류를 넣어 두면 코드만 보는 조회가 터진다.
     */
    private Long idOfBusinessScoped(String table, String code) {
        return jdbc.queryForObject(
                "SELECT id FROM " + table + " WHERE business_id = ? AND code = ?",
                Long.class, businessId(), code);
    }

    private Long userId(String email) {
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private Long businessId() {
        return idOf("businesses", "TBIZ");
    }

    private Long insertType(String code, String name) {
        jdbc.update("""
                INSERT INTO document_types (business_id, code, name, display_order, active)
                VALUES (?, ?, ?, 1, true)
                """, businessId(), code, name);
        return idOfBusinessScoped("document_types", code);
    }

    /** 올린 PDF 문서. storage_path가 있어야 V1 제약을 지난다. */
    private Long insertFileDocument(String title, Long typeId, String effectiveDate, boolean active) {
        jdbc.update("""
                INSERT INTO documents
                    (business_id, title, document_type_id, effective_date, source_type,
                     storage_path, file_name, file_size, index_status, active, created_by)
                VALUES (?, ?, ?, ?, 'FILE', ?, ?, 1024, 'READY', ?, ?)
                """,
                businessId(), title, typeId, Date.valueOf(effectiveDate),
                "docs/" + title + ".pdf", title + ".pdf", active,
                userId("t-admin@example.com"));
        return documentIdOf(title);
    }

    private Long insertFileDocument(String title, Long typeId, String effectiveDate) {
        return insertFileDocument(title, typeId, effectiveDate, true);
    }

    /** 외부 주소 문서. 색인 대상이 아니라 index_status가 NONE이어야 한다(V3 제약). */
    private Long insertLinkDocument(String title, Long typeId, String url) {
        jdbc.update("""
                INSERT INTO documents
                    (business_id, title, document_type_id, effective_date, source_type,
                     url, index_status, active, created_by)
                VALUES (?, ?, ?, DATE '2026-11-01', 'LINK', ?, 'NONE', true, ?)
                """, businessId(), title, typeId, url, userId("t-admin@example.com"));
        return documentIdOf(title);
    }

    private Long documentIdOf(String title) {
        return jdbc.queryForObject(
                "SELECT id FROM documents WHERE business_id = ? AND title = ?",
                Long.class, businessId(), title);
    }

    /** 다른 사업과 그 사업의 문서 하나. 픽스처에 사업이 하나뿐이라 여기서 만든다. */
    private Long insertOtherBusiness() {
        jdbc.update("""
                INSERT INTO businesses (code, name, display_order, active)
                VALUES ('OBIZ', '다른 사업', 9, true)
                """);
        return idOf("businesses", "OBIZ");
    }

    // =====================================================
    // DOC01 목록
    // =====================================================

    @Test
    @DisplayName("활성 세션이면 사업의 문서를 본다. 시행일 내림차순이다")
    void 목록은_시행일_내림차순이다() throws Exception {
        Long type = insertType("TDT1", "지침");
        insertFileDocument("오래된 지침", type, "2026-01-01");
        insertFileDocument("새 지침", type, "2026-11-01");
        insertFileDocument("가운데 지침", type, "2026-06-01");

        mockMvc.perform(get("/api/documents")
                        .session(assignee())
                        .param("businessId", String.valueOf(businessId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.items[0].title").value("새 지침"))
                .andExpect(jsonPath("$.items[1].title").value("가운데 지침"))
                .andExpect(jsonPath("$.items[2].title").value("오래된 지침"));
    }

    @Test
    @DisplayName("다른 사업의 문서는 볼 수 없다")
    void 다른_사업은_403이다() throws Exception {
        Long other = insertOtherBusiness();

        mockMvc.perform(get("/api/documents")
                        .session(assignee())
                        .param("businessId", String.valueOf(other)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("승인 대기자는 문서를 볼 수 없다. 목록도 상세도 파일도 막는다")
    void 승인_대기자는_문서를_볼_수_없다() throws Exception {
        Long type = insertType("TPEND", "대기 확인용");
        Long id = insertFileDocument("대기자 차단 확인", type, "2026-11-01");
        MockHttpSession session = pending();

        // 목록·상세·파일을 따로 본다. 명세 1.2가 화면 숨김과 별개로 모든 서버 요청과
        // 파일 내려받기에서 검사하라고 해서다
        mockMvc.perform(get("/api/documents")
                        .session(session)
                        .param("businessId", String.valueOf(businessId())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/documents/" + id).session(session))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/documents/" + id + "/file").session(session))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("없는 사업도 403이다. 존재 여부를 흘리지 않는다")
    void 없는_사업은_403이다() throws Exception {
        mockMvc.perform(get("/api/documents")
                        .session(admin())
                        .param("businessId", "999999"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("내려둔 문서는 목록에 나오지 않는다")
    void 비활성_문서는_빠진다() throws Exception {
        Long type = insertType("TDT1", "지침");
        insertFileDocument("살아 있는 지침", type, "2026-11-01");
        insertFileDocument("내려둔 지침", type, "2026-11-02", false);

        mockMvc.perform(get("/api/documents")
                        .session(assignee())
                        .param("businessId", String.valueOf(businessId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].title").value("살아 있는 지침"));
    }

    @Test
    @DisplayName("관리자는 내려둔 문서도 본다. 되살리려면 찾을 수 있어야 한다")
    void 관리자는_비활성_문서도_본다() throws Exception {
        Long type = insertType("TDT1", "지침");
        insertFileDocument("살아 있는 지침", type, "2026-11-01");
        insertFileDocument("내려둔 지침", type, "2026-11-02", false);

        mockMvc.perform(get("/api/documents")
                        .session(admin())
                        .param("businessId", String.valueOf(businessId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].title").value("내려둔 지침"))
                .andExpect(jsonPath("$.items[0].active").value(false));
    }

    @Test
    @DisplayName("제목으로 찾는다")
    void 제목으로_검색한다() throws Exception {
        Long type = insertType("TDT1", "지침");
        insertFileDocument("출결 관리 지침", type, "2026-11-01");
        insertFileDocument("환불 규정", type, "2026-11-02");

        mockMvc.perform(get("/api/documents")
                        .session(assignee())
                        .param("businessId", String.valueOf(businessId()))
                        .param("q", "출결"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].title").value("출결 관리 지침"));
    }

    @Test
    @DisplayName("문서 종류로 거른다")
    void 종류로_거른다() throws Exception {
        Long guide = insertType("TDT1", "지침");
        Long form = insertType("TDT2", "서식");
        insertFileDocument("출결 관리 지침", guide, "2026-11-01");
        insertFileDocument("환불 신청서", form, "2026-11-02");

        mockMvc.perform(get("/api/documents")
                        .session(assignee())
                        .param("businessId", String.valueOf(businessId()))
                        .param("typeId", String.valueOf(form)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].title").value("환불 신청서"));
    }

    @Test
    @DisplayName("size가 100을 넘으면 400이다")
    void size가_100을_넘으면_400이다() throws Exception {
        mockMvc.perform(get("/api/documents")
                        .session(assignee())
                        .param("businessId", String.valueOf(businessId()))
                        .param("size", "101"))
                .andExpect(status().isBadRequest());
    }

    // =====================================================
    // DOC02 상세
    // =====================================================

    @Test
    @DisplayName("상세에 저장 경로를 싣지 않는다")
    void 상세는_저장_경로를_숨긴다() throws Exception {
        Long type = insertType("TDT1", "지침");
        Long id = insertFileDocument("출결 관리 지침", type, "2026-11-01");

        mockMvc.perform(get("/api/documents/" + id).session(assignee()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("출결 관리 지침"))
                .andExpect(jsonPath("$.sourceType").value("FILE"))
                .andExpect(jsonPath("$.fileName").value("출결 관리 지침.pdf"))
                .andExpect(jsonPath("$.storagePath").doesNotExist());
    }

    @Test
    @DisplayName("외부 주소 문서는 url이 담기고 색인 대상이 아니다")
    void 링크_문서는_색인하지_않는다() throws Exception {
        Long type = insertType("TDT1", "지침");
        Long id = insertLinkDocument("외부 안내", type, "https://example.com/guide");

        mockMvc.perform(get("/api/documents/" + id).session(assignee()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceType").value("LINK"))
                .andExpect(jsonPath("$.url").value("https://example.com/guide"))
                .andExpect(jsonPath("$.indexStatus").value("NONE"));
    }

    @Test
    @DisplayName("내려둔 문서의 상세는 404다. 있다는 사실도 알리지 않는다")
    void 비활성_문서_상세는_404다() throws Exception {
        Long type = insertType("TDT1", "지침");
        Long id = insertFileDocument("내려둔 지침", type, "2026-11-01", false);

        mockMvc.perform(get("/api/documents/" + id).session(assignee()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("관리자는 내려둔 문서의 상세를 본다")
    void 관리자는_비활성_문서_상세를_본다() throws Exception {
        Long type = insertType("TDT1", "지침");
        Long id = insertFileDocument("내려둔 지침", type, "2026-11-01", false);

        mockMvc.perform(get("/api/documents/" + id).session(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    @DisplayName("없는 문서는 404다")
    void 없는_문서는_404다() throws Exception {
        mockMvc.perform(get("/api/documents/999999").session(assignee()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("숫자가 아닌 id는 400이다")
    void 숫자가_아닌_id는_400이다() throws Exception {
        mockMvc.perform(get("/api/documents/abc").session(assignee()))
                .andExpect(status().isBadRequest());
    }
}