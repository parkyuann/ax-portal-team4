package com.axportal.document;

import com.axportal.document.domain.Document;
import com.axportal.document.domain.IndexStatus;
import com.axportal.document.index.NlpIndexClient;
import com.axportal.document.index.NlpUnavailableException;
import com.axportal.document.index.dto.IndexAccepted;
import com.axportal.document.index.dto.JobStatus;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.ResourceAccessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

/**
 * 색인 요청과 상태 반영.
 *
 * NlpIndexClient는 가짜로 바꾼다. 진짜를 쓰면 NLP 서버가 떠 있어야 하고 그쪽 상태에
 * 따라 결과가 흔들린다. 여기서 보려는 것은 클라이언트가 돌려준 값을 문서 상태로
 * 어떻게 옮기는지다.
 *
 * 주기 작업은 끈다. 테스트가 서비스를 직접 불러 순서를 정한다.
 *
 * 재시도 간격은 비운다. 여기서는 실패가 곧바로 FAILED로 남는 동작을 본다.
 * 재시도와 교체 전환은 DocumentFileReplaceIndexTest가 본다.
 */
@SpringBootTest(properties = {
        "app.auth.mode=demo",
        "app.document.index-poll.enabled=false",
        "app.document.index-retry-delays="
})
@Sql("/permission-fixture.sql")
@Transactional
class DocumentIndexTest {

    @Autowired DocumentIndexService documentIndexService;
    @Autowired DocumentRepository documentRepository;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean NlpIndexClient nlpIndexClient;

    private Long businessId() {
        return jdbc.queryForObject(
                "SELECT id FROM businesses WHERE code = ?", Long.class, "TBIZ");
    }

    private Long insertType() {
        jdbc.update("""
                INSERT INTO document_types (business_id, code, name, display_order, active)
                VALUES (?, 'TDT1', '지침', 1, true)
                """, businessId());
        return jdbc.queryForObject(
                "SELECT id FROM document_types WHERE business_id = ? AND code = ?",
                Long.class, businessId(), "TDT1");
    }

    /** 올려 둔 PDF 문서. 등록 API를 거치지 않아 저장 폴더를 쓰지 않는다. */
    private Long insertQueuedDocument(String title) {
        jdbc.update("""
                INSERT INTO documents
                    (business_id, title, document_type_id, effective_date, source_type,
                     storage_path, file_name, file_size, file_hash, index_status, active, created_by)
                VALUES (?, ?, ?, DATE '2026-11-01', 'FILE',
                        'docs/x.pdf', 'x.pdf', 100, 'abc123', 'QUEUED', true,
                        (SELECT id FROM users WHERE email = 't-admin@example.com'))
                """, businessId(), title, insertType());
        return jdbc.queryForObject(
                "SELECT id FROM documents WHERE business_id = ? AND title = ?",
                Long.class, businessId(), title);
    }

    private Long insertLinkDocument(String title) {
        jdbc.update("""
                INSERT INTO documents
                    (business_id, title, document_type_id, effective_date, source_type,
                     url, index_status, active, created_by)
                VALUES (?, ?, ?, DATE '2026-11-01', 'LINK',
                        'https://example.com/g', 'NONE', true,
                        (SELECT id FROM users WHERE email = 't-admin@example.com'))
                """, businessId(), title, insertType());
        return jdbc.queryForObject(
                "SELECT id FROM documents WHERE business_id = ? AND title = ?",
                Long.class, businessId(), title);
    }

    /**
     * 색인 실행 행. NLP가 만드는 행이라 테스트가 대신 넣는다.
     *
     * documents.current_index_version_id가 복합 외래키라 실제로 있는 행이어야
     * 전환이 저장된다.
     */
    private Long insertIndexVersion(Long documentId, int pageCount) {
        jdbc.update("""
                INSERT INTO document_index_versions
                    (document_id, file_version, embedding_model, embedding_model_revision,
                     embedding_dim, chunk_count, page_count, completed_at)
                VALUES (?, 1, 'test-model', 'r1', 384, 3, ?, now())
                """, documentId, pageCount);
        return jdbc.queryForObject(
                "SELECT id FROM document_index_versions WHERE document_id = ?",
                Long.class, documentId);
    }

    private Document reload(Long id) {
        return documentRepository.findById(id).orElseThrow();
    }

    private NlpUnavailableException unavailable() {
        return new NlpUnavailableException(new ResourceAccessException("연결 실패"));
    }

    // =====================================================
    // 요청
    // =====================================================

    @Test
    @DisplayName("대기 중인 문서에 색인을 요청하고 작업 번호를 적는다")
    void 색인을_요청한다() {
        Long id = insertQueuedDocument("출결 관리 지침");
        given(nlpIndexClient.requestIndex(any())).willReturn(new IndexAccepted("job-1"));

        assertThat(documentIndexService.pendingRequestIds()).contains(id);
        documentIndexService.requestOne(id);

        Document document = reload(id);
        assertThat(document.getIndexJobId()).isEqualTo("job-1");
        assertThat(document.getIndexStatus()).isEqualTo(IndexStatus.QUEUED);
    }

    @Test
    @DisplayName("NLP에 닿지 못하면 그대로 둔다. 다음 회차가 다시 보낸다")
    void 닿지_못하면_그대로_둔다() {
        Long id = insertQueuedDocument("출결 관리 지침");
        given(nlpIndexClient.requestIndex(any())).willThrow(unavailable());

        documentIndexService.requestOne(id);

        Document document = reload(id);
        assertThat(document.getIndexJobId()).isNull();
        assertThat(document.getIndexStatus()).isEqualTo(IndexStatus.QUEUED);
    }

    @Test
    @DisplayName("링크 문서는 색인 요청 대상이 아니다")
    void 링크는_요청하지_않는다() {
        Long id = insertLinkDocument("외부 안내");

        assertThat(documentIndexService.pendingRequestIds()).doesNotContain(id);
    }

    @Test
    @DisplayName("이미 보낸 문서는 다시 보내지 않는다")
    void 이미_보냈으면_다시_보내지_않는다() {
        Long id = insertQueuedDocument("출결 관리 지침");
        given(nlpIndexClient.requestIndex(any())).willReturn(new IndexAccepted("job-1"));
        documentIndexService.requestOne(id);

        assertThat(documentIndexService.pendingRequestIds()).doesNotContain(id);
        assertThat(documentIndexService.runningIds()).contains(id);
    }

    // =====================================================
    // 상태 반영
    // =====================================================

    @Test
    @DisplayName("READY를 받으면 검색 색인을 바꾸고 쪽수를 채운다")
    void READY면_색인을_전환한다() {
        Long id = insertQueuedDocument("출결 관리 지침");
        jdbc.update("UPDATE documents SET index_job_id = 'job-1' WHERE id = ?", id);
        Long versionId = insertIndexVersion(id, 12);
        given(nlpIndexClient.getJobStatus("job-1")).willReturn(Optional.of(new JobStatus(
                "READY", null, String.valueOf(versionId), 3, 12,
                "test-model", "r1", 384)));

        documentIndexService.pollOne(id);

        Document document = reload(id);
        assertThat(document.getIndexStatus()).isEqualTo(IndexStatus.READY);
        assertThat(document.getCurrentIndexVersionId()).isEqualTo(versionId);
        assertThat(document.getPageCount()).isEqualTo(12);
        assertThat(document.getIndexedAt()).isNotNull();
    }

    @Test
    @DisplayName("색인 번호가 없으면 실패로 적는다")
    void 색인_번호가_없으면_실패다() {
        Long id = insertQueuedDocument("출결 관리 지침");
        jdbc.update("UPDATE documents SET index_job_id = 'job-1' WHERE id = ?", id);
        given(nlpIndexClient.getJobStatus("job-1")).willReturn(Optional.of(new JobStatus(
                "READY", null, null, 3, 12, "test-model", "r1", 384)));

        documentIndexService.pollOne(id);

        assertThat(reload(id).getIndexStatus()).isEqualTo(IndexStatus.FAILED);
    }

    @Test
    @DisplayName("NO_TEXT를 받으면 검색에서 빠진다")
    void NO_TEXT를_반영한다() {
        Long id = insertQueuedDocument("스캔본");
        jdbc.update("UPDATE documents SET index_job_id = 'job-1' WHERE id = ?", id);
        given(nlpIndexClient.getJobStatus("job-1")).willReturn(Optional.of(new JobStatus(
                "NO_TEXT", "글자가 없습니다", null, 0, 5, null, null, null)));

        documentIndexService.pollOne(id);

        Document document = reload(id);
        assertThat(document.getIndexStatus()).isEqualTo(IndexStatus.NO_TEXT);
        assertThat(document.getCurrentIndexVersionId()).isNull();
    }

    @Test
    @DisplayName("FAILED를 받으면 사유를 적는다")
    void FAILED를_반영한다() {
        Long id = insertQueuedDocument("깨진 파일");
        jdbc.update("UPDATE documents SET index_job_id = 'job-1' WHERE id = ?", id);
        given(nlpIndexClient.getJobStatus("job-1")).willReturn(Optional.of(new JobStatus(
                "FAILED", "암호가 걸린 파일입니다", null, null, null, null, null, null)));

        documentIndexService.pollOne(id);

        Document document = reload(id);
        assertThat(document.getIndexStatus()).isEqualTo(IndexStatus.FAILED);
        assertThat(document.getIndexMessage()).isEqualTo("암호가 걸린 파일입니다");
    }

    @Test
    @DisplayName("PROCESSING이면 계속 본다")
    void PROCESSING이면_계속_본다() {
        Long id = insertQueuedDocument("출결 관리 지침");
        jdbc.update("UPDATE documents SET index_job_id = 'job-1' WHERE id = ?", id);
        given(nlpIndexClient.getJobStatus("job-1")).willReturn(Optional.of(new JobStatus(
                "PROCESSING", null, null, null, null, null, null, null)));

        documentIndexService.pollOne(id);

        assertThat(reload(id).getIndexStatus()).isEqualTo(IndexStatus.PROCESSING);
        assertThat(documentIndexService.runningIds()).contains(id);
    }

    @Test
    @DisplayName("NLP가 작업을 모르면 실패로 적고 멈춘다")
    void 작업을_모르면_실패다() {
        Long id = insertQueuedDocument("출결 관리 지침");
        jdbc.update("UPDATE documents SET index_job_id = 'job-1' WHERE id = ?", id);
        given(nlpIndexClient.getJobStatus("job-1")).willReturn(Optional.empty());

        documentIndexService.pollOne(id);

        Document document = reload(id);
        assertThat(document.getIndexStatus()).isEqualTo(IndexStatus.FAILED);
        assertThat(documentIndexService.runningIds()).doesNotContain(id);
    }

    @Test
    @DisplayName("상태를 묻지 못하면 아무것도 바꾸지 않는다")
    void 묻지_못하면_그대로_둔다() {
        Long id = insertQueuedDocument("출결 관리 지침");
        jdbc.update("UPDATE documents SET index_job_id = 'job-1' WHERE id = ?", id);
        given(nlpIndexClient.getJobStatus("job-1")).willThrow(unavailable());

        documentIndexService.pollOne(id);

        Document document = reload(id);
        assertThat(document.getIndexStatus()).isEqualTo(IndexStatus.QUEUED);
        assertThat(document.getIndexMessage()).isNull();
        assertThat(documentIndexService.runningIds()).contains(id);
    }

    @Test
    @DisplayName("모르는 상태 값은 실패로 적는다. 계속 물어도 달라지지 않는다")
    void 모르는_상태는_실패다() {
        Long id = insertQueuedDocument("출결 관리 지침");
        jdbc.update("UPDATE documents SET index_job_id = 'job-1' WHERE id = ?", id);
        given(nlpIndexClient.getJobStatus("job-1")).willReturn(Optional.of(new JobStatus(
                "WAT", null, null, null, null, null, null, null)));

        documentIndexService.pollOne(id);

        assertThat(reload(id).getIndexStatus()).isEqualTo(IndexStatus.FAILED);
    }
}