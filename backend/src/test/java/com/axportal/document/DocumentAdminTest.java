package com.axportal.document;

import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * DOC04 등록과 DOC03 내려받기.
 *
 * 저장 폴더는 build 아래를 쓴다. 테스트가 DB는 롤백해도 파일은 되돌리지 않아서,
 * 저장소 안에 쌓이면 지저분해진다. build는 clean으로 지워진다.
 */
@SpringBootTest(properties = {
        "app.auth.mode=demo",
        "app.document.storage-dir=build/test-documents"
})
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class DocumentAdminTest {

    /** 앞 다섯 바이트가 %PDF- 라야 통과한다. */
    private static final byte[] PDF = "%PDF-1.7 test body".getBytes(StandardCharsets.UTF_8);

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;

    /**
     * 영속성 컨텍스트를 비운다.
     *
     * 테스트가 한 트랜잭션이라 API가 만든 엔티티가 그대로 남아 있다. jdbc로 DB를
     * 직접 고쳐도 findById는 캐시에 있는 예전 인스턴스를 돌려준다. 비우고 나야
     * 바뀐 값을 읽는다.
     */
    private void reload() {
        em.flush();
        em.clear();
    }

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

    private Long businessId() {
        return jdbc.queryForObject(
                "SELECT id FROM businesses WHERE code = ?", Long.class, "TBIZ");
    }

    private Long insertType(String code, String name, boolean active) {
        jdbc.update("""
                INSERT INTO document_types (business_id, code, name, display_order, active)
                VALUES (?, ?, ?, 1, ?)
                """, businessId(), code, name, active);
        return jdbc.queryForObject(
                "SELECT id FROM document_types WHERE business_id = ? AND code = ?",
                Long.class, businessId(), code);
    }

    private Long insertType() {
        return insertType("TDT1", "지침", true);
    }

    private MockMultipartFile pdf(String fileName) {
        return new MockMultipartFile("file", fileName, "application/pdf", PDF);
    }

    /** 등록하고 만들어진 문서 id를 돌려준다. */
    private Long createFileDocument(MockHttpSession session, Long typeId, String title)
            throws Exception {
        MvcResult result = mockMvc.perform(multipart("/api/admin/documents")
                        .file(pdf(title + ".pdf"))
                        .param("businessId", String.valueOf(businessId()))
                        .param("title", title)
                        .param("typeId", String.valueOf(typeId))
                        .param("effectiveDate", "2026-11-01")
                        .param("sourceType", "FILE")
                        .session(session)
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andReturn();
        return jdbc.queryForObject(
                "SELECT id FROM documents WHERE business_id = ? AND title = ?",
                Long.class, businessId(), title);
    }

    // =====================================================
    // DOC04 등록
    // =====================================================

    @Test
    @DisplayName("관리자는 PDF 문서를 등록한다. 색인은 대기 상태로 둔다")
    void 관리자는_파일_문서를_등록한다() throws Exception {
        Long type = insertType();

        mockMvc.perform(multipart("/api/admin/documents")
                        .file(pdf("출결 관리 지침.pdf"))
                        .param("businessId", String.valueOf(businessId()))
                        .param("title", "출결 관리 지침")
                        .param("typeId", String.valueOf(type))
                        .param("effectiveDate", "2026-11-01")
                        .param("sourceType", "FILE")
                        .session(admin())
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("출결 관리 지침"))
                .andExpect(jsonPath("$.sourceType").value("FILE"))
                .andExpect(jsonPath("$.fileName").value("출결 관리 지침.pdf"))
                .andExpect(jsonPath("$.fileSize").value(PDF.length))
                .andExpect(jsonPath("$.indexStatus").value("QUEUED"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.url").doesNotExist())
                .andExpect(jsonPath("$.storagePath").doesNotExist());
    }

    @Test
    @DisplayName("저장 경로에 원본 파일명을 쓰지 않는다")
    void 저장_경로에_파일명을_쓰지_않는다() throws Exception {
        Long type = insertType();
        Long id = createFileDocument(admin(), type, "출결 관리 지침");

        String path = jdbc.queryForObject(
                "SELECT storage_path FROM documents WHERE id = ?", String.class, id);
        assertThat(path).doesNotContain("출결");
        assertThat(path).startsWith(businessId() + "/");
        assertThat(path).endsWith(".pdf");
    }

    @Test
    @DisplayName("링크 문서는 색인 대상이 아니다")
    void 링크_문서를_등록한다() throws Exception {
        Long type = insertType();

        mockMvc.perform(multipart("/api/admin/documents")
                        .param("businessId", String.valueOf(businessId()))
                        .param("title", "외부 안내")
                        .param("typeId", String.valueOf(type))
                        .param("effectiveDate", "2026-11-01")
                        .param("sourceType", "LINK")
                        .param("url", "https://example.com/guide")
                        .session(admin())
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sourceType").value("LINK"))
                .andExpect(jsonPath("$.url").value("https://example.com/guide"))
                .andExpect(jsonPath("$.indexStatus").value("NONE"))
                .andExpect(jsonPath("$.fileName").doesNotExist());
    }

    @Test
    @DisplayName("관리자가 아니면 등록할 수 없다")
    void 관리자가_아니면_등록할_수_없다() throws Exception {
        Long type = insertType();

        mockMvc.perform(multipart("/api/admin/documents")
                        .file(pdf("지침.pdf"))
                        .param("businessId", String.valueOf(businessId()))
                        .param("title", "지침")
                        .param("typeId", String.valueOf(type))
                        .param("effectiveDate", "2026-11-01")
                        .param("sourceType", "FILE")
                        .session(assignee())
                        .with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("CSRF 토큰이 없으면 관리자라도 등록할 수 없다")
    void CSRF가_없으면_거부한다() throws Exception {
        Long type = insertType();

        mockMvc.perform(multipart("/api/admin/documents")
                        .file(pdf("지침.pdf"))
                        .param("businessId", String.valueOf(businessId()))
                        .param("title", "지침")
                        .param("typeId", String.valueOf(type))
                        .param("effectiveDate", "2026-11-01")
                        .param("sourceType", "FILE")
                        .session(admin()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("CSRF 토큰이 없으면 관리자라도 수정할 수 없다")
    void CSRF가_없으면_수정도_거부한다() throws Exception {
        Long type = insertType();
        Long id = createFileDocument(admin(), type, "수정 CSRF 확인");

        mockMvc.perform(patch("/api/admin/documents/" + id)
                        .session(admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"바꾼다","version":%d}""".formatted(versionOf(id))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("확장자만 pdf인 파일은 415다. 내용을 본다")
    void 내용이_PDF가_아니면_415다() throws Exception {
        Long type = insertType();
        MockMultipartFile fake = new MockMultipartFile(
                "file", "지침.pdf", "application/pdf", "PK".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/admin/documents")
                        .file(fake)
                        .param("businessId", String.valueOf(businessId()))
                        .param("title", "지침")
                        .param("typeId", String.valueOf(type))
                        .param("effectiveDate", "2026-11-01")
                        .param("sourceType", "FILE")
                        .session(admin())
                        .with(csrf()))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    @DisplayName("PDF가 아닌 형식은 415다")
    void 다른_형식은_415다() throws Exception {
        Long type = insertType();
        MockMultipartFile png = new MockMultipartFile(
                "file", "그림.png", "image/png", PDF);

        mockMvc.perform(multipart("/api/admin/documents")
                        .file(png)
                        .param("businessId", String.valueOf(businessId()))
                        .param("title", "그림")
                        .param("typeId", String.valueOf(type))
                        .param("effectiveDate", "2026-11-01")
                        .param("sourceType", "FILE")
                        .session(admin())
                        .with(csrf()))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    @DisplayName("파일과 주소를 함께 보내면 422다")
    void 파일과_주소를_함께_보내면_422다() throws Exception {
        Long type = insertType();

        mockMvc.perform(multipart("/api/admin/documents")
                        .file(pdf("지침.pdf"))
                        .param("businessId", String.valueOf(businessId()))
                        .param("title", "지침")
                        .param("typeId", String.valueOf(type))
                        .param("effectiveDate", "2026-11-01")
                        .param("sourceType", "FILE")
                        .param("url", "https://example.com/guide")
                        .session(admin())
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("url"));
    }

    @Test
    @DisplayName("파일도 주소도 없으면 422다")
    void 파일이_없으면_422다() throws Exception {
        Long type = insertType();

        mockMvc.perform(multipart("/api/admin/documents")
                        .param("businessId", String.valueOf(businessId()))
                        .param("title", "지침")
                        .param("typeId", String.valueOf(type))
                        .param("effectiveDate", "2026-11-01")
                        .param("sourceType", "FILE")
                        .session(admin())
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("file"));
    }

    @Test
    @DisplayName("https가 아닌 주소는 422다")
    void http_주소는_422다() throws Exception {
        Long type = insertType();

        mockMvc.perform(multipart("/api/admin/documents")
                        .param("businessId", String.valueOf(businessId()))
                        .param("title", "외부 안내")
                        .param("typeId", String.valueOf(type))
                        .param("effectiveDate", "2026-11-01")
                        .param("sourceType", "LINK")
                        .param("url", "http://example.com/guide")
                        .session(admin())
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("url"));
    }

    @Test
    @DisplayName("내려둔 문서 종류에는 등록할 수 없다")
    void 비활성_종류는_422다() throws Exception {
        Long type = insertType("TDT9", "안 쓰는 종류", false);

        mockMvc.perform(multipart("/api/admin/documents")
                        .file(pdf("지침.pdf"))
                        .param("businessId", String.valueOf(businessId()))
                        .param("title", "지침")
                        .param("typeId", String.valueOf(type))
                        .param("effectiveDate", "2026-11-01")
                        .param("sourceType", "FILE")
                        .session(admin())
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("INACTIVE"));
    }

    @Test
    @DisplayName("제목이 비면 422다")
    void 제목이_비면_422다() throws Exception {
        Long type = insertType();

        mockMvc.perform(multipart("/api/admin/documents")
                        .file(pdf("지침.pdf"))
                        .param("businessId", String.valueOf(businessId()))
                        .param("title", "   ")
                        .param("typeId", String.valueOf(type))
                        .param("effectiveDate", "2026-11-01")
                        .param("sourceType", "FILE")
                        .session(admin())
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("title"));
    }

    @Test
    @DisplayName("날짜 형식이 틀리면 422다")
    void 날짜가_틀리면_422다() throws Exception {
        Long type = insertType();

        mockMvc.perform(multipart("/api/admin/documents")
                        .file(pdf("지침.pdf"))
                        .param("businessId", String.valueOf(businessId()))
                        .param("title", "지침")
                        .param("typeId", String.valueOf(type))
                        .param("effectiveDate", "2026/11/01")
                        .param("sourceType", "FILE")
                        .session(admin())
                        .with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("effectiveDate"));
    }

    // =====================================================
    // DOC03 내려받기
    // =====================================================

    @Test
    @DisplayName("올린 파일을 그대로 내려받는다")
    void 파일을_내려받는다() throws Exception {
        Long type = insertType();
        Long id = createFileDocument(admin(), type, "출결 관리 지침");

        mockMvc.perform(get("/api/documents/" + id + "/file").session(assignee()))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string(HttpHeaders.ACCEPT_RANGES, "bytes"))
                .andExpect(content().bytes(PDF));
    }

    @Test
    @DisplayName("Range를 주면 그 구간만 206으로 준다")
    void Range를_주면_206이다() throws Exception {
        Long type = insertType();
        Long id = createFileDocument(admin(), type, "출결 관리 지침");

        mockMvc.perform(get("/api/documents/" + id + "/file")
                        .session(assignee())
                        .header(HttpHeaders.RANGE, "bytes=0-4"))
                .andExpect(status().isPartialContent())
                .andExpect(header().string(HttpHeaders.CONTENT_RANGE, "bytes 0-4/" + PDF.length))
                .andExpect(content().bytes("%PDF-".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    @DisplayName("형식이 틀린 Range는 무시하고 전체를 준다")
    void 형식이_틀린_Range는_전체를_준다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, insertType(), "Range 형식 확인");

        // bytes= 가 아니라 파싱에서 터진다. 규칙은 무시하고 전체를 주는 것이다
        mockMvc.perform(get("/api/documents/" + id + "/file")
                        .header(HttpHeaders.RANGE, "items=0-1")
                        .session(session))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.CONTENT_RANGE));
    }

    @Test
    @DisplayName("읽을 수 없는 Range는 416이다")
    void 잘못된_Range는_416이다() throws Exception {
        Long type = insertType();
        Long id = createFileDocument(admin(), type, "출결 관리 지침");

        mockMvc.perform(get("/api/documents/" + id + "/file")
                        .session(assignee())
                        .header(HttpHeaders.RANGE, "bytes=99999-"))
                .andExpect(status().isRequestedRangeNotSatisfiable())
                .andExpect(header().string(HttpHeaders.CONTENT_RANGE, "bytes */" + PDF.length));
    }

    @Test
    @DisplayName("링크 문서에 파일을 요청하면 409다")
    void 링크_문서의_파일은_409다() throws Exception {
        Long type = insertType();
        jdbc.update("""
                INSERT INTO documents
                    (business_id, title, document_type_id, effective_date, source_type,
                     url, index_status, active, created_by)
                VALUES (?, '외부 안내', ?, DATE '2026-11-01', 'LINK',
                        'https://example.com/guide', 'NONE', true,
                        (SELECT id FROM users WHERE email = 't-admin@example.com'))
                """, businessId(), type);
        Long id = jdbc.queryForObject(
                "SELECT id FROM documents WHERE business_id = ? AND title = ?",
                Long.class, businessId(), "외부 안내");

        mockMvc.perform(get("/api/documents/" + id + "/file").session(assignee()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("NOT_FILE_DOCUMENT"));
    }

    @Test
    @DisplayName("내려둔 문서의 파일은 404다")
    void 비활성_문서의_파일은_404다() throws Exception {
        Long type = insertType();
        Long id = createFileDocument(admin(), type, "내려둘 지침");
        jdbc.update("UPDATE documents SET active = false WHERE id = ?", id);
        reload();

        mockMvc.perform(get("/api/documents/" + id + "/file").session(assignee()))
                .andExpect(status().isNotFound());
    }

    // =====================================================
    // DOC05 수정과 비활성화
    // =====================================================

    /**
     * 지금 version을 읽는다.
     *
     * Hibernate가 @Version 필드를 0부터 시작한다. DB 컬럼 기본값이 1이어도 INSERT에
     * 0을 넣는다. 그래서 만든 직후 값을 숫자로 적어 두면 틀린다.
     */
    private int versionOf(Long id) {
        return jdbc.queryForObject(
                "SELECT version FROM documents WHERE id = ?", Integer.class, id);
    }

    private Long auditCount(String action) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action = ?", Long.class, action);
    }

    private org.springframework.test.web.servlet.ResultActions patchDocument(
            MockHttpSession session, Long id, String body) throws Exception {
        return mockMvc.perform(patch("/api/admin/documents/" + id)
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(csrf()));
    }

    @Test
    @DisplayName("관리자는 제목과 시행일을 바꾼다")
    void 제목과_시행일을_바꾼다() throws Exception {
        Long type = insertType();
        Long id = createFileDocument(admin(), type, "출결 관리 지침");
        int before = versionOf(id);

        patchDocument(admin(), id, """
                {"title":"출결 관리 지침 개정","effectiveDate":"2027-01-01","version":%d}"""
                .formatted(before))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("출결 관리 지침 개정"))
                .andExpect(jsonPath("$.effectiveDate").value("2027-01-01"))
                .andExpect(jsonPath("$.version").value(before + 1));
    }

    @Test
    @DisplayName("보내지 않은 필드는 그대로 둔다")
    void 보내지_않은_필드는_유지한다() throws Exception {
        Long type = insertType();
        Long id = createFileDocument(admin(), type, "출결 관리 지침");

        patchDocument(admin(), id, """
                {"title":"이름만 바꾼다","version":%d}""".formatted(versionOf(id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("이름만 바꾼다"))
                .andExpect(jsonPath("$.effectiveDate").value("2026-11-01"))
                .andExpect(jsonPath("$.typeId").value(String.valueOf(type)))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    @DisplayName("내리면 담당자 목록에서 빠지고 되살리면 돌아온다")
    void 내렸다_되살린다() throws Exception {
        Long type = insertType();
        Long id = createFileDocument(admin(), type, "출결 관리 지침");

        patchDocument(admin(), id, """
                {"active":false,"version":%d}""".formatted(versionOf(id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(get("/api/documents")
                        .session(assignee())
                        .param("businessId", String.valueOf(businessId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        patchDocument(admin(), id, """
                {"active":true,"version":%d}""".formatted(versionOf(id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));

        mockMvc.perform(get("/api/documents")
                        .session(assignee())
                        .param("businessId", String.valueOf(businessId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    @DisplayName("version이 다르면 409다")
    void version이_다르면_409다() throws Exception {
        Long type = insertType();
        Long id = createFileDocument(admin(), type, "출결 관리 지침");

        patchDocument(admin(), id, """
                {"title":"바꾼다","version":99}""")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("VERSION_CONFLICT"));
    }

    @Test
    @DisplayName("version을 빼면 422다")
    void version이_없으면_422다() throws Exception {
        Long type = insertType();
        Long id = createFileDocument(admin(), type, "출결 관리 지침");

        patchDocument(admin(), id, """
                {"title":"바꾼다"}""")
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    @DisplayName("관리자가 아니면 수정할 수 없다")
    void 관리자가_아니면_수정할_수_없다() throws Exception {
        Long type = insertType();
        Long id = createFileDocument(admin(), type, "출결 관리 지침");

        patchDocument(assignee(), id, """
                {"title":"바꾼다","version":%d}""".formatted(versionOf(id)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("다른 사업의 문서 종류로는 바꿀 수 없다")
    void 다른_사업의_종류로는_못_바꾼다() throws Exception {
        Long type = insertType();
        Long id = createFileDocument(admin(), type, "출결 관리 지침");

        jdbc.update("""
                INSERT INTO businesses (code, name, display_order, active)
                VALUES ('OBIZ', '다른 사업', 9, true)
                """);
        jdbc.update("""
                INSERT INTO document_types (business_id, code, name, display_order, active)
                VALUES ((SELECT id FROM businesses WHERE code = 'OBIZ'),
                        'ODT1', '남의 종류', 1, true)
                """);
        Long otherType = jdbc.queryForObject(
                "SELECT id FROM document_types WHERE code = ?", Long.class, "ODT1");

        patchDocument(admin(), id, """
                {"typeId":"%d","version":%d}""".formatted(otherType, versionOf(id)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].code").value("BUSINESS_MISMATCH"));
    }

    @Test
    @DisplayName("없는 문서는 404다")
    void 없는_문서_수정은_404다() throws Exception {
        patchDocument(admin(), 999999L, """
                {"title":"바꾼다","version":1}""")
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("등록과 수정은 감사 로그를 남긴다")
    void 감사_로그를_남긴다() throws Exception {
        Long type = insertType();
        long before = auditCount("DOCUMENT_CREATE");

        Long id = createFileDocument(admin(), type, "출결 관리 지침");
        assertThat(auditCount("DOCUMENT_CREATE")).isEqualTo(before + 1);

        long beforeUpdate = auditCount("DOCUMENT_UPDATE");
        patchDocument(admin(), id, """
                {"title":"바꾼다","version":%d}""".formatted(versionOf(id)))
                .andExpect(status().isOk());
        assertThat(auditCount("DOCUMENT_UPDATE")).isEqualTo(beforeUpdate + 1);
    }
}