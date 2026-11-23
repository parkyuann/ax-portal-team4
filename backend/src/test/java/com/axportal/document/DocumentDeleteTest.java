package com.axportal.document;

import com.axportal.template.TaskTemplateRepository;
import com.axportal.template.domain.TaskTemplate;
import com.axportal.template.domain.TemplateBase;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * DOC07 문서 삭제와 DOC08 파일 제거.
 *
 * 테스트는 트랜잭션이 끝나면 DB를 되돌리지만 파일은 되돌리지 않는다. 저장 폴더를
 * build 아래로 두고 clean에 맡긴다.
 *
 * 설정을 DocumentAdminTest와 똑같이 두었다. 스프링 컨텍스트를 함께 쓰려는 것이다.
 * 색인 스케줄러는 켜져 있어도 상관없다. 테스트 행은 커밋되지 않아 보이지 않는다.
 */
@SpringBootTest(properties = {
        "app.auth.mode=demo",
        "app.document.storage-dir=build/test-documents"
})
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class DocumentDeleteTest {

    private static final byte[] PDF = "%PDF-1.7 test body".getBytes(StandardCharsets.UTF_8);

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired DocumentStorage documentStorage;

    /**
     * 파일 삭제를 가로채 무엇을 지우라고 했는지 본다.
     *
     * 실제 삭제는 커밋 뒤에 일어나는데 이 테스트는 롤백으로 끝나 그 시점이 오지
     * 않는다. 그래서 "지울 경로를 맞게 넘겼는가"까지만 여기서 보고, 정말 지워지는지는
     * DocumentStorageTest가 따로 본다.
     */
    @MockitoBean DocumentFileCleanup documentFileCleanup;
    @Autowired TaskTemplateRepository taskTemplateRepository;

    // =====================================================
    // DOC07 삭제
    // =====================================================

    @Test
    @DisplayName("관리자는 참조 없는 문서를 지운다. 파일도 함께 사라진다")
    void 참조_없는_문서를_지운다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "지울 문서");
        String path = storagePathOf(id);
        assertThat(Files.exists(documentStorage.resolve(path))).isTrue();

        deleteDocument(session, id, "WRONG_FILE").andExpect(status().isNoContent());

        assertThat(documentCount(id)).isZero();
        verify(documentFileCleanup).afterCommit(path);
    }

    @Test
    @DisplayName("링크 문서도 지운다. 지울 파일만 없다")
    void 링크_문서도_지운다() throws Exception {
        MockHttpSession session = admin();
        Long id = createLinkDocument(session, "외부 지침");

        deleteDocument(session, id, "DUPLICATE").andExpect(status().isNoContent());

        assertThat(documentCount(id)).isZero();
    }

    @Test
    @DisplayName("템플릿이 쓰는 문서는 409다. 템플릿 이름을 알려준다")
    void 템플릿이_쓰는_문서는_409다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "참조된 문서");
        insertTemplate("개강 안내 발송", id);
        reload();

        deleteDocument(session, id, "DUPLICATE")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DOCUMENT_IN_USE"))
                .andExpect(jsonPath("$.error.fields[0].field").value("templates"))
                .andExpect(jsonPath("$.error.fields[0].code").value("IN_USE"))
                .andExpect(jsonPath("$.error.fields[0].message")
                        .value(containsString("개강 안내 발송")));

        assertThat(documentCount(id)).isOne();
        assertThat(Files.exists(documentStorage.resolve(storagePathOf(id)))).isTrue();
    }

    @Test
    @DisplayName("내려둔 문서도 지울 수 있다. 비활성은 삭제와 다른 상태다")
    void 내려둔_문서도_지운다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "내려둔 문서");
        jdbc.update("UPDATE documents SET active = false WHERE id = ?", id);
        reload();

        deleteDocument(session, id, "PERSONAL_DATA").andExpect(status().isNoContent());

        assertThat(documentCount(id)).isZero();
    }

    @Test
    @DisplayName("reason이 없으면 422다")
    void reason이_없으면_422다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "사유 없는 삭제");

        mockMvc.perform(delete("/api/admin/documents/" + id).session(session).with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("reason"))
                .andExpect(jsonPath("$.error.fields[0].code").value("REQUIRED"));

        assertThat(documentCount(id)).isOne();
    }

    @Test
    @DisplayName("정해진 값이 아닌 reason은 422다. 자유 입력을 받지 않는다")
    void 모르는_reason은_422다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "사유 틀린 삭제");

        deleteDocument(session, id, "그냥 지우고 싶어서")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("reason"))
                .andExpect(jsonPath("$.error.fields[0].code").value("INVALID"));

        assertThat(documentCount(id)).isOne();
    }

    @Test
    @DisplayName("관리자가 아니면 지울 수 없다")
    void 관리자가_아니면_지울_수_없다() throws Exception {
        Long id = createFileDocument(admin(), "권한 확인용");

        deleteDocument(assignee(), id, "WRONG_FILE").andExpect(status().isForbidden());

        assertThat(documentCount(id)).isOne();
    }

    @Test
    @DisplayName("CSRF 토큰이 없으면 관리자라도 지울 수 없다")
    void CSRF가_없으면_지울_수_없다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "CSRF 확인용");

        mockMvc.perform(delete("/api/admin/documents/" + id)
                        .param("reason", "WRONG_FILE")
                        .session(session))
                .andExpect(status().isForbidden());

        assertThat(documentCount(id)).isOne();
    }

    @Test
    @DisplayName("CSRF 토큰이 없으면 관리자라도 파일을 지울 수 없다")
    void CSRF가_없으면_파일을_지울_수_없다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "파일 CSRF 확인용");

        mockMvc.perform(delete("/api/admin/documents/" + id + "/file")
                        .param("reason", "WRONG_FILE")
                        .session(session))
                .andExpect(status().isForbidden());

        assertThat(stringOf(id, "storage_path")).isNotNull();
    }

    @Test
    @DisplayName("없는 문서는 404다")
    void 없는_문서는_404다() throws Exception {
        deleteDocument(admin(), 9_999_999L, "WRONG_FILE").andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("삭제는 감사 로그에 사유만 남긴다. 제목과 파일명은 넣지 않는다")
    void 삭제는_감사_로그를_남긴다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "로그 확인용");
        long before = auditCount("DOCUMENT_DELETE");

        deleteDocument(session, id, "PERSONAL_DATA").andExpect(status().isNoContent());

        assertThat(auditCount("DOCUMENT_DELETE")).isEqualTo(before + 1);
        assertThat(reasonOf("DOCUMENT_DELETE", id)).isEqualTo("PERSONAL_DATA");
        // 지우려던 내용이 감사 표에 남으면 삭제가 완결되지 않는다
        assertThat(changesOf("DOCUMENT_DELETE", id)).doesNotContain("로그 확인용");
    }

    // =====================================================
    // DOC08 파일 제거
    // =====================================================

    @Test
    @DisplayName("파일만 지우면 문서 행은 남고 색인 상태는 NONE이 된다")
    void 파일만_지우면_문서는_남는다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "파일만 지울 문서");
        String path = storagePathOf(id);
        // 색인이 끝난 문서로 만들어 둔다. 색인 판 행까지 있는 경우는 6단계에서 함께 본다
        jdbc.update("UPDATE documents SET index_status = 'READY', page_count = 7 WHERE id = ?",
                id);
        reload();

        removeFile(session, id, "PERSONAL_DATA").andExpect(status().isNoContent());

        assertThat(documentCount(id)).isOne();
        verify(documentFileCleanup).afterCommit(path);
        assertThat(stringOf(id, "storage_path")).isNull();
        assertThat(stringOf(id, "file_name")).isNull();
        assertThat(stringOf(id, "file_hash")).isNull();
        assertThat(stringOf(id, "index_status")).isEqualTo("NONE");
        assertThat(jdbc.queryForObject(
                "SELECT file_removed_at IS NOT NULL FROM documents WHERE id = ?",
                Boolean.class, id)).isTrue();
    }

    @Test
    @DisplayName("참조가 있어도 파일은 지울 수 있다. 잘못 올린 파일을 걷어내야 한다")
    void 참조가_있어도_파일은_지운다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "참조된 문서의 파일");
        insertTemplate("수료 명단 제출", id);
        reload();

        removeFile(session, id, "WRONG_FILE").andExpect(status().isNoContent());

        assertThat(stringOf(id, "storage_path")).isNull();
    }

    @Test
    @DisplayName("링크 문서의 파일을 지우려 하면 409다")
    void 링크_문서의_파일_제거는_409다() throws Exception {
        MockHttpSession session = admin();
        Long id = createLinkDocument(session, "외부 주소 문서");

        removeFile(session, id, "WRONG_FILE")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("NOT_FILE_DOCUMENT"));
    }

    @Test
    @DisplayName("이미 파일을 지운 문서는 다시 불러도 204다")
    void 파일_제거는_두_번_불러도_204다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "두 번 지울 문서");

        removeFile(session, id, "WRONG_FILE").andExpect(status().isNoContent());
        long before = auditCount("DOCUMENT_FILE_PURGE");
        removeFile(session, id, "WRONG_FILE").andExpect(status().isNoContent());

        // 두 번째 호출은 바꾼 것이 없어 로그를 남기지 않는다
        assertThat(auditCount("DOCUMENT_FILE_PURGE")).isEqualTo(before);
    }

    @Test
    @DisplayName("파일 제거도 reason이 필요하다")
    void 파일_제거도_reason이_필요하다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "사유 없는 파일 제거");

        mockMvc.perform(delete("/api/admin/documents/" + id + "/file")
                        .session(session).with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error.fields[0].field").value("reason"));

        assertThat(stringOf(id, "storage_path")).isNotNull();
    }

    @Test
    @DisplayName("관리자가 아니면 파일을 지울 수 없다")
    void 관리자가_아니면_파일을_지울_수_없다() throws Exception {
        Long id = createFileDocument(admin(), "파일 권한 확인용");

        removeFile(assignee(), id, "WRONG_FILE").andExpect(status().isForbidden());

        assertThat(stringOf(id, "storage_path")).isNotNull();
    }

    @Test
    @DisplayName("파일 제거는 감사 로그를 남긴다")
    void 파일_제거는_감사_로그를_남긴다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "파일 로그 확인용");
        long before = auditCount("DOCUMENT_FILE_PURGE");

        removeFile(session, id, "PERSONAL_DATA").andExpect(status().isNoContent());

        assertThat(auditCount("DOCUMENT_FILE_PURGE")).isEqualTo(before + 1);
        assertThat(reasonOf("DOCUMENT_FILE_PURGE", id)).isEqualTo("PERSONAL_DATA");
        assertThat(changesOf("DOCUMENT_FILE_PURGE", id)).doesNotContain("파일 로그 확인용");
    }

    @Test
    @DisplayName("파일을 지우면 내려받기가 404다")
    void 파일을_지우면_내려받기가_404다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "내려받기 확인용");
        mockMvc.perform(get("/api/documents/" + id + "/file").session(session))
                .andExpect(status().isOk());

        removeFile(session, id, "PERSONAL_DATA").andExpect(status().isNoContent());
        reload();

        mockMvc.perform(get("/api/documents/" + id + "/file").session(session))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("파일을 지워도 상세는 보인다. 지운 시각이 찍힌다")
    void 파일을_지워도_상세는_보인다() throws Exception {
        MockHttpSession session = admin();
        Long id = createFileDocument(session, "상세 확인용");

        removeFile(session, id, "WRONG_FILE").andExpect(status().isNoContent());
        reload();

        mockMvc.perform(get("/api/documents/" + id).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("상세 확인용"))
                .andExpect(jsonPath("$.sourceType").value("FILE"))
                .andExpect(jsonPath("$.indexStatus").value("NONE"))
                .andExpect(jsonPath("$.fileName").doesNotExist())
                .andExpect(jsonPath("$.fileRemovedAt").exists());
    }

    @Test
    @DisplayName("로그인하지 않으면 401이다")
    void 로그인하지_않으면_401이다() throws Exception {
        mockMvc.perform(delete("/api/admin/documents/1")
                        .param("reason", "WRONG_FILE")
                        .with(csrf()))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(delete("/api/admin/documents/1/file")
                        .param("reason", "WRONG_FILE")
                        .with(csrf()))
                .andExpect(status().isUnauthorized());
    }

    // =====================================================
    // 도우미
    // =====================================================

    /**
     * 영속성 컨텍스트를 비운다.
     *
     * 테스트가 한 트랜잭션이라 jdbc로 DB를 고쳐도 findById는 캐시에 있는 예전
     * 인스턴스를 돌려준다. 비우고 나야 바뀐 값을 읽는다.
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

    private Long areaId() {
        return jdbc.queryForObject(
                "SELECT id FROM areas WHERE business_id = ? AND code = ?",
                Long.class, businessId(), "TAREA1");
    }

    /** 문서 종류를 한 번만 만들어 두고 다시 쓴다. dev-seed의 코드와 겹치지 않게 TDEL이다. */
    private Long typeId() {
        Integer found = jdbc.queryForObject(
                "SELECT count(*) FROM document_types WHERE business_id = ? AND code = ?",
                Integer.class, businessId(), "TDEL");
        if (found == null || found == 0) {
            jdbc.update("""
                    INSERT INTO document_types (business_id, code, name, display_order, active)
                    VALUES (?, ?, ?, 1, true)
                    """, businessId(), "TDEL", "삭제 테스트 종류");
        }
        return jdbc.queryForObject(
                "SELECT id FROM document_types WHERE business_id = ? AND code = ?",
                Long.class, businessId(), "TDEL");
    }

    private Long createFileDocument(MockHttpSession session, String title) throws Exception {
        mockMvc.perform(multipart("/api/admin/documents")
                        .file(new MockMultipartFile("file", title + ".pdf",
                                "application/pdf", PDF))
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

    private void insertTemplate(String name, Long documentId) {
        taskTemplateRepository.saveAndFlush(TaskTemplate.create(
                businessId(), "TPL-" + documentId, name, "준비", areaId(), List.of(),
                TemplateBase.START, 0, null, null, null, null, documentId, false, true));
    }

    private ResultActions deleteDocument(MockHttpSession session, Long id, String reason)
            throws Exception {
        return mockMvc.perform(delete("/api/admin/documents/" + id)
                .param("reason", reason)
                .session(session)
                .with(csrf()));
    }

    private ResultActions removeFile(MockHttpSession session, Long id, String reason)
            throws Exception {
        return mockMvc.perform(delete("/api/admin/documents/" + id + "/file")
                .param("reason", reason)
                .session(session)
                .with(csrf()));
    }

    private int documentCount(Long id) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM documents WHERE id = ?", Integer.class, id);
    }

    private String stringOf(Long id, String column) {
        return jdbc.queryForObject(
                "SELECT " + column + " FROM documents WHERE id = ?", String.class, id);
    }

    private String storagePathOf(Long id) {
        return stringOf(id, "storage_path");
    }

    /** jsonb에서 사유만 꺼낸다. */
    private String reasonOf(String action, Long documentId) {
        return jdbc.queryForObject("""
                SELECT changes ->> 'reason' FROM audit_logs
                 WHERE action = ? AND target_type = 'DOCUMENT' AND target_id = ?
                """, String.class, action, String.valueOf(documentId));
    }

    private String changesOf(String action, Long documentId) {
        return jdbc.queryForObject("""
                SELECT changes::text FROM audit_logs
                 WHERE action = ? AND target_type = 'DOCUMENT' AND target_id = ?
                """, String.class, action, String.valueOf(documentId));
    }

    private long auditCount(String action) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action = ?", Long.class, action);
    }
}