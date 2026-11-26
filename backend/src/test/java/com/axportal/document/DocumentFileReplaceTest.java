package com.axportal.document;

import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * DOC06 파일 교체 API.
 *
 * 색인이 끝나 파일이 바뀌는 쪽은 DocumentFileReplaceIndexTest가 본다. 여기서는 교체를
 * 요청한 순간의 상태를 본다. 이전 판이 그대로 쓰이는지, 대기 값이 맞게 들어가는지,
 * 거부해야 할 요청을 거부하는지다.
 *
 * 설정은 DocumentDeleteTest와 같게 두어 스프링 컨텍스트를 함께 쓴다.
 */
@SpringBootTest(properties = {
        "app.auth.mode=demo",
        "app.document.storage-dir=build/test-documents"
})
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class DocumentFileReplaceTest {

    private static final byte[] OLD_PDF = "%PDF-1.7 old body".getBytes(StandardCharsets.UTF_8);
    private static final byte[] NEW_PDF = "%PDF-1.7 new body".getBytes(StandardCharsets.UTF_8);

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired DocumentStorage documentStorage;
    @Autowired EntityManager em;

    /** 실제 삭제는 커밋 뒤라 롤백으로 끝나는 이 테스트에서는 넘긴 경로만 본다. */
    @MockitoBean DocumentFileCleanup documentFileCleanup;

    // =====================================================
    // 교체 요청
    // =====================================================

    @Test
    @DisplayName("교체하면 새 파일은 대기로 두고 현재 파일은 그대로다")
    void 교체하면_대기로_둔다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "교체할 문서");
        String oldPath = stringOf(id, "storage_path");
        String oldHash = stringOf(id, "file_hash");

        replace(session, id, newPdf("바뀐 파일.pdf"), versionOf(id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fileName").value("교체할 문서.pdf"))
                .andExpect(jsonPath("$.fileSize").value(OLD_PDF.length))
                .andExpect(jsonPath("$.indexStatus").value("QUEUED"))
                .andExpect(jsonPath("$.storagePath").doesNotExist());

        assertThat(stringOf(id, "storage_path")).isEqualTo(oldPath);
        assertThat(stringOf(id, "file_hash")).isEqualTo(oldHash);
        assertThat(intOf(id, "file_version")).isEqualTo(1);

        String pendingPath = stringOf(id, "pending_storage_path");
        assertThat(pendingPath).isNotNull().isNotEqualTo(oldPath);
        assertThat(stringOf(id, "pending_file_name")).isEqualTo("바뀐 파일.pdf");
        assertThat(intOf(id, "pending_file_version")).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT pending_file_size FROM documents WHERE id = ?",
                Long.class, id)).isEqualTo(NEW_PDF.length);
        assertThat(Files.exists(documentStorage.resolve(pendingPath))).isTrue();
        assertThat(Files.exists(documentStorage.resolve(oldPath))).isTrue();
        verify(documentFileCleanup, never()).afterCommit(anyString());
        // 저장이나 커밋이 실패하면 새 파일이 고아로 남지 않도록 롤백 시 지우게 등록한다
        verify(documentFileCleanup).ifRolledBack(pendingPath);
    }

    @Test
    @DisplayName("교체 중에도 내려받기는 이전 파일을 준다")
    void 교체_중에는_이전_파일을_준다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "열람 유지");

        replace(session, id, newPdf("바뀐 파일.pdf"), versionOf(id)).andExpect(status().isOk());

        mockMvc.perform(get("/api/documents/" + id + "/file").session(assignee()))
                .andExpect(status().isOk())
                .andExpect(content().bytes(OLD_PDF));

        mockMvc.perform(get("/api/documents/" + id + "/file").session(assignee())
                        .param("fileVersion", "1"))
                .andExpect(status().isOk())
                .andExpect(content().bytes(OLD_PDF));
        mockMvc.perform(get("/api/documents/" + id + "/file").session(assignee())
                        .param("fileVersion", "2"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("VERSION_CONFLICT"));
    }

    @Test
    @DisplayName("감사 로그에는 해시와 크기만 남기고 파일 이름은 남기지 않는다")
    void 감사_로그에는_파일_이름을_남기지_않는다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "감사 확인");
        String oldHash = stringOf(id, "file_hash");

        replace(session, id, newPdf("홍길동 이력.pdf"), versionOf(id)).andExpect(status().isOk());

        String changes = jdbc.queryForObject("""
                SELECT changes::text FROM audit_logs
                 WHERE action = 'DOCUMENT_FILE_REPLACE'
                   AND target_type = 'DOCUMENT' AND target_id = ?
                """, String.class, String.valueOf(id));
        assertThat(changes).contains(oldHash)
                .contains(stringOf(id, "pending_file_hash"))
                .contains("newFileSize")
                .doesNotContain("홍길동");
    }

    @Test
    @DisplayName("대기 중에 다시 교체하면 이전 대기 파일은 지우고 번호는 다시 쓰지 않는다")
    void 다시_교체하면_이전_대기_파일을_지운다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "두 번 교체");

        replace(session, id, newPdf("첫째.pdf"), versionOf(id)).andExpect(status().isOk());
        String firstPending = stringOf(id, "pending_storage_path");

        // 내용이 같으면 같은 파일로 보고 건너뛰므로 두 번째는 다른 내용을 올린다
        MockMultipartFile second = new MockMultipartFile("file", "둘째.pdf", "application/pdf",
                "%PDF-1.7 second body".getBytes(StandardCharsets.UTF_8));
        replace(session, id, second, versionOf(id)).andExpect(status().isOk());

        assertThat(stringOf(id, "pending_storage_path")).isNotEqualTo(firstPending);
        assertThat(stringOf(id, "pending_file_name")).isEqualTo("둘째.pdf");
        assertThat(intOf(id, "pending_file_version")).isEqualTo(3);
        verify(documentFileCleanup).afterCommit(firstPending);
    }

    @Test
    @DisplayName("색인 행이 쓴 번호는 다시 쓰지 않는다")
    void 색인_행의_번호를_건너뛴다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "번호 건너뛰기");
        // 실패한 시도가 남긴 행이다. 이 번호를 다시 쓰면 NLP가 행을 만들 때 유일 제약에 걸린다
        jdbc.update("""
                INSERT INTO document_index_versions
                    (document_id, file_version, embedding_model, embedding_model_revision,
                     embedding_dim, chunk_count, page_count, completed_at)
                VALUES (?, 2, 'test-model', 'r1', 384, 1, 1, now())
                """, id);

        replace(session, id, newPdf("바뀐 파일.pdf"), versionOf(id)).andExpect(status().isOk());

        assertThat(intOf(id, "pending_file_version")).isEqualTo(3);
    }

    @Test
    @DisplayName("같은 파일을 다시 올리면 교체하지 않고 색인도 다시 돌리지 않는다")
    void 같은_파일이면_교체하지_않는다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "같은 파일");
        // 등록 직후라 색인이 진행 중이다
        MockMultipartFile same = new MockMultipartFile(
                "file", "같은 파일.pdf", "application/pdf", OLD_PDF);

        replace(session, id, same, versionOf(id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fileName").value("같은 파일.pdf"));

        assertThat(stringOf(id, "pending_storage_path")).isNull();
        assertThat(intOf(id, "file_version")).isEqualTo(1);
        assertThat(auditCount("DOCUMENT_FILE_REPLACE")).isZero();
    }

    @Test
    @DisplayName("색인이 실패한 문서는 같은 파일을 다시 올려 재시도할 수 있다")
    void 실패한_문서는_같은_파일로_재시도한다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "재시도 파일");
        jdbc.update("UPDATE documents SET index_status = 'FAILED' WHERE id = ?", id);
        em.flush();
        em.clear();
        MockMultipartFile same = new MockMultipartFile(
                "file", "재시도 파일.pdf", "application/pdf", OLD_PDF);

        replace(session, id, same, versionOf(id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.indexStatus").value("QUEUED"));

        assertThat(stringOf(id, "pending_storage_path")).isNotNull();
        assertThat(auditCount("DOCUMENT_FILE_REPLACE")).isOne();
    }

    @Test
    @DisplayName("파일을 지운 문서에 올리면 대기 없이 바로 현재 파일이 된다")
    void 지운_문서에_올리면_바로_현재_파일이다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "지웠다가 올림");
        removeFile(session, id).andExpect(status().isNoContent());
        assertThat(stringOf(id, "storage_path")).isNull();

        replace(session, id, newPdf("다시 올림.pdf"), versionOf(id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fileName").value("다시 올림.pdf"))
                .andExpect(jsonPath("$.fileRemovedAt").doesNotExist())
                .andExpect(jsonPath("$.indexStatus").value("QUEUED"));

        assertThat(stringOf(id, "storage_path")).isNotNull();
        assertThat(stringOf(id, "pending_storage_path")).isNull();
        assertThat(intOf(id, "file_version")).isEqualTo(2);
    }

    // =====================================================
    // 거부
    // =====================================================

    @Test
    @DisplayName("version이 다르면 409고 아무것도 바뀌지 않는다")
    void version이_다르면_409다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "충돌 확인");

        replace(session, id, newPdf("바뀐 파일.pdf"), versionOf(id) + 5)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("VERSION_CONFLICT"));

        assertThat(stringOf(id, "pending_storage_path")).isNull();
    }

    @Test
    @DisplayName("version이 없거나 숫자가 아니면 422다")
    void version이_없으면_422다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "version 확인");

        mockMvc.perform(put(id).file(newPdf("a.pdf")).session(session).with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("version"));
        mockMvc.perform(put(id).file(newPdf("a.pdf")).param("version", "abc")
                        .session(session).with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("version"));
    }

    @Test
    @DisplayName("파일이 없으면 422다")
    void 파일이_없으면_422다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "파일 확인");

        mockMvc.perform(put(id).param("version", String.valueOf(versionOf(id)))
                        .session(session).with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("file"));
    }

    @Test
    @DisplayName("PDF가 아니면 415고 대기 파일을 만들지 않는다")
    void PDF가_아니면_415다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "형식 확인");
        MockMultipartFile fake = new MockMultipartFile(
                "file", "가짜.pdf", "application/pdf", "PK".getBytes(StandardCharsets.UTF_8));

        replace(session, id, fake, versionOf(id)).andExpect(status().isUnsupportedMediaType());

        assertThat(stringOf(id, "pending_storage_path")).isNull();
    }

    @Test
    @DisplayName("내려둔 문서는 교체할 수 없다. 404다")
    void 내려둔_문서는_404다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "내려둔 문서");
        jdbc.update("UPDATE documents SET active = false WHERE id = ?", id);
        em.flush();
        em.clear();

        replace(session, id, newPdf("바뀐 파일.pdf"), versionOf(id))
                .andExpect(status().isNotFound());

        assertThat(stringOf(id, "pending_storage_path")).isNull();
    }

    @Test
    @DisplayName("링크 문서는 409다")
    void 링크_문서는_409다() throws Exception {
        MockHttpSession session = admin();
        Long id = createLinkDocument(session, "링크 문서");

        replace(session, id, newPdf("a.pdf"), versionOf(id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("NOT_FILE_DOCUMENT"));
    }

    @Test
    @DisplayName("없는 문서는 404, 숫자가 아닌 id는 400이다")
    void 없는_문서는_404다() throws Exception {
        MockHttpSession session = admin();

        mockMvc.perform(put("999999").file(newPdf("a.pdf")).param("version", "0")
                        .session(session).with(csrf()))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("abc").file(newPdf("a.pdf")).param("version", "0")
                        .session(session).with(csrf()))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("관리자가 아니면 403이고 CSRF 토큰이 없어도 403이다")
    void 관리자가_아니면_403이다() throws Exception {
        Long id = createFileDocument(admin(), "권한 확인");
        int version = versionOf(id);

        replace(assignee(), id, newPdf("a.pdf"), version).andExpect(status().isForbidden());
        mockMvc.perform(put(String.valueOf(id)).file(newPdf("a.pdf"))
                        .param("version", String.valueOf(version)).session(admin()))
                .andExpect(status().isForbidden());

        assertThat(stringOf(id, "pending_storage_path")).isNull();
    }

    // =====================================================
    // 삭제와 파일 제거가 대기 파일도 치운다
    // =====================================================

    @Test
    @DisplayName("파일을 제거하면 대기 중인 새 파일도 함께 지운다")
    void 파일_제거는_대기_파일도_지운다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "제거 확인");
        replace(session, id, newPdf("바뀐 파일.pdf"), versionOf(id)).andExpect(status().isOk());
        String pending = stringOf(id, "pending_storage_path");
        String current = stringOf(id, "storage_path");

        removeFile(session, id).andExpect(status().isNoContent());

        assertThat(stringOf(id, "pending_storage_path")).isNull();
        assertThat(intOfNullable(id, "pending_file_version")).isNull();
        verify(documentFileCleanup).afterCommit(pending);
        verify(documentFileCleanup).afterCommit(current);
    }

    @Test
    @DisplayName("문서를 삭제하면 대기 중인 새 파일도 함께 지운다")
    void 삭제는_대기_파일도_지운다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "삭제 확인");
        replace(session, id, newPdf("바뀐 파일.pdf"), versionOf(id)).andExpect(status().isOk());
        String pending = stringOf(id, "pending_storage_path");

        mockMvc.perform(delete("/api/admin/documents/" + id)
                        .param("reason", "WRONG_FILE").session(session).with(csrf()))
                .andExpect(status().isNoContent());

        verify(documentFileCleanup).afterCommit(pending);
    }

    // =====================================================
    // 도우미
    // =====================================================

    private MockMultipartFile newPdf(String fileName) {
        return new MockMultipartFile("file", fileName, "application/pdf", NEW_PDF);
    }

    private org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder
    put(Object id) {
        return multipart(HttpMethod.PUT, "/api/admin/documents/" + id + "/file");
    }

    private ResultActions replace(MockHttpSession session, Long id, MockMultipartFile file,
                                  int version) throws Exception {
        return mockMvc.perform(put(id).file(file)
                .param("version", String.valueOf(version))
                .session(session)
                .with(csrf()));
    }

    private ResultActions removeFile(MockHttpSession session, Long id) throws Exception {
        return mockMvc.perform(delete("/api/admin/documents/" + id + "/file")
                .param("reason", "WRONG_FILE")
                .session(session)
                .with(csrf()));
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

    private Long typeId() {
        jdbc.update("""
                INSERT INTO document_types (business_id, code, name, display_order, active)
                VALUES (?, 'TDT1', '지침', 1, true)
                ON CONFLICT DO NOTHING
                """, businessId());
        return jdbc.queryForObject(
                "SELECT id FROM document_types WHERE business_id = ? AND code = 'TDT1'",
                Long.class, businessId());
    }

    private Long createFileDocument(MockHttpSession session, String title) throws Exception {
        mockMvc.perform(multipart("/api/admin/documents")
                        .file(new MockMultipartFile(
                                "file", title + ".pdf", "application/pdf", OLD_PDF))
                        .param("businessId", String.valueOf(businessId()))
                        .param("title", title)
                        .param("typeId", String.valueOf(typeId()))
                        .param("effectiveDate", "2026-11-01")
                        .param("sourceType", "FILE")
                        .session(session)
                        .with(csrf()))
                .andExpect(status().isCreated());
        return idOf(title);
    }

    private Long createLinkDocument(MockHttpSession session, String title) throws Exception {
        mockMvc.perform(multipart("/api/admin/documents")
                        .param("businessId", String.valueOf(businessId()))
                        .param("title", title)
                        .param("typeId", String.valueOf(typeId()))
                        .param("effectiveDate", "2026-11-01")
                        .param("sourceType", "LINK")
                        .param("url", "https://example.com/guide.pdf")
                        .session(session)
                        .with(csrf()))
                .andExpect(status().isCreated());
        return idOf(title);
    }

    private Long idOf(String title) {
        return jdbc.queryForObject(
                "SELECT id FROM documents WHERE business_id = ? AND title = ?",
                Long.class, businessId(), title);
    }

    /** Hibernate가 @Version을 0부터 시작하므로 만든 직후 값을 적어 두지 않고 DB에서 읽는다. */
    private int versionOf(Long id) {
        return intOf(id, "version");
    }

    private String stringOf(Long id, String column) {
        return jdbc.queryForObject(
                "SELECT " + column + " FROM documents WHERE id = ?", String.class, id);
    }

    private int intOf(Long id, String column) {
        return jdbc.queryForObject(
                "SELECT " + column + " FROM documents WHERE id = ?", Integer.class, id);
    }

    private long auditCount(String action) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action = ?", Long.class, action);
    }

    private Integer intOfNullable(Long id, String column) {
        return jdbc.queryForObject(
                "SELECT " + column + " FROM documents WHERE id = ?", Integer.class, id);
    }
}
