package com.axportal.document;

import com.axportal.document.domain.Document;
import com.axportal.document.domain.IndexStatus;
import com.axportal.document.index.NlpIndexClient;
import com.axportal.document.index.NlpUnavailableException;
import com.axportal.document.index.dto.IndexAccepted;
import com.axportal.document.index.dto.IndexRequest;
import com.axportal.document.index.dto.JobStatus;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * DOC06 교체 전환과 색인 재시도.
 *
 * 교체 요청 자체는 DocumentFileReplaceTest가 본다. 여기서는 색인 서비스가 새 파일을
 * 보내는지, READY에서 파일과 색인을 한 번에 바꾸는지, 실패했을 때 재시도하는지를 본다.
 *
 * NLP 클라이언트와 파일 삭제는 가짜로 바꾼다. 재시도 간격은 기본값(60초, 300초)을 쓴다.
 * 주기 작업은 끄고 서비스를 직접 불러 순서를 정한다.
 */
@SpringBootTest(properties = {
        "app.auth.mode=demo",
        "app.document.index-poll.enabled=false",
        "app.document.index-retry-delays=60,300"
})
@Sql("/permission-fixture.sql")
@Transactional
class DocumentFileReplaceIndexTest {

    @Autowired DocumentIndexService documentIndexService;
    @Autowired DocumentRepository documentRepository;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @MockitoBean NlpIndexClient nlpIndexClient;
    @MockitoBean DocumentFileCleanup documentFileCleanup;

    // =====================================================
    // 요청 대상
    // =====================================================

    @Test
    @DisplayName("교체 중인 문서는 새 파일을 색인 대상으로 보낸다")
    void 새_파일을_보낸다() {
        Long id = insertReplacing("교체 요청");
        given(nlpIndexClient.requestIndex(any())).willReturn(new IndexAccepted("job-1"));

        documentIndexService.requestOne(id);

        ArgumentCaptor<IndexRequest> captor = ArgumentCaptor.forClass(IndexRequest.class);
        verify(nlpIndexClient).requestIndex(captor.capture());
        IndexRequest sent = captor.getValue();
        assertThat(sent.storagePath()).isEqualTo("docs/new.pdf");
        assertThat(sent.fileHash()).isEqualTo("newhash");
        assertThat(sent.fileSize()).isEqualTo(200L);
        assertThat(sent.fileVersion()).isEqualTo(2);
    }

    // =====================================================
    // 전환
    // =====================================================

    @Test
    @DisplayName("READY면 파일과 색인을 한 번에 바꾸고 이전 색인과 파일을 정리한다")
    void READY면_한_번에_바꾼다() {
        Long id = insertReplacing("전환");
        Long oldVersion = insertIndexVersion(id, 1, 7);
        jdbc.update("UPDATE documents SET current_index_version_id = ?, page_count = 7, "
                + "index_status = 'READY' WHERE id = ?", oldVersion, id);
        jdbc.update("UPDATE documents SET index_status = 'PROCESSING', index_job_id = 'job-1' "
                + "WHERE id = ?", id);
        Long newVersion = insertIndexVersion(id, 2, 9);
        insertChunk(id, oldVersion);
        insertChunk(id, newVersion);
        flush();
        given(nlpIndexClient.getJobStatus("job-1")).willReturn(ready(newVersion, 9));

        documentIndexService.pollOne(id);
        flush();

        Document document = reload(id);
        assertThat(document.getIndexStatus()).isEqualTo(IndexStatus.READY);
        assertThat(document.getStoragePath()).isEqualTo("docs/new.pdf");
        assertThat(document.getFileName()).isEqualTo("new.pdf");
        assertThat(document.getFileHash()).isEqualTo("newhash");
        assertThat(document.getFileVersion()).isEqualTo(2);
        assertThat(document.getCurrentIndexVersionId()).isEqualTo(newVersion);
        assertThat(document.getPageCount()).isEqualTo(9);
        assertThat(document.getFileReplacedAt()).isNotNull();
        assertThat(document.hasPending()).isFalse();
        assertThat(count("document_index_versions", id)).isEqualTo(1);
        assertThat(count("document_chunks", id)).isEqualTo(1);
        verify(documentFileCleanup).afterCommit("docs/old.pdf");
    }

    @Test
    @DisplayName("READY가 아닌 동안에는 이전 파일과 색인이 그대로다")
    void 처리_중에는_이전_판이_그대로다() {
        Long id = insertReplacing("처리 중");
        jdbc.update("UPDATE documents SET index_job_id = 'job-1' WHERE id = ?", id);
        given(nlpIndexClient.getJobStatus("job-1")).willReturn(Optional.of(new JobStatus(
                "PROCESSING", null, null, null, null, null, null, null)));

        documentIndexService.pollOne(id);

        Document document = reload(id);
        assertThat(document.getStoragePath()).isEqualTo("docs/old.pdf");
        assertThat(document.hasPending()).isTrue();
        verify(documentFileCleanup, never()).afterCommit(any());
    }

    @Test
    @DisplayName("다른 문서의 색인 번호면 전환하지 않고 멈춘다")
    void 남의_색인_번호면_전환하지_않는다() {
        Long id = insertReplacing("남의 번호");
        Long other = insertReplacing("다른 문서");
        Long foreign = insertIndexVersion(other, 2, 3);
        jdbc.update("UPDATE documents SET index_job_id = 'job-1' WHERE id = ?", id);
        given(nlpIndexClient.getJobStatus("job-1")).willReturn(ready(foreign, 3));

        documentIndexService.pollOne(id);

        Document document = reload(id);
        assertThat(document.getIndexStatus()).isEqualTo(IndexStatus.FAILED);
        assertThat(document.getStoragePath()).isEqualTo("docs/old.pdf");
        assertThat(document.hasPending()).isTrue();
    }

    @Test
    @DisplayName("같은 문서의 이전 판 색인 번호가 와도 전환하지 않고 멈춘다")
    void 이전_판의_색인_번호면_전환하지_않는다() {
        Long id = insertReplacing("이전 판 번호");
        // file_version 1은 교체 전 파일의 색인이다. 이번에 보낸 파일은 2판이다
        Long oldVersion = insertIndexVersion(id, 1, 7);
        jdbc.update("UPDATE documents SET index_job_id = 'job-1' WHERE id = ?", id);
        flush();
        given(nlpIndexClient.getJobStatus("job-1")).willReturn(ready(oldVersion, 7));

        documentIndexService.pollOne(id);

        Document document = reload(id);
        assertThat(document.getIndexStatus()).isEqualTo(IndexStatus.FAILED);
        assertThat(document.getStoragePath()).isEqualTo("docs/old.pdf");
        assertThat(document.hasPending()).isTrue();
        assertThat(document.getCurrentIndexVersionId()).isNull();
        verify(documentFileCleanup, never()).afterCommit(any());
    }

    @Test
    @DisplayName("처리 중인 상태를 다시 확인해도 version이 올라가지 않는다")
    void 처리_중을_다시_확인해도_version이_그대로다() {
        Long id = insertReplacing("처리 중 확인");
        jdbc.update("UPDATE documents SET index_job_id = 'job-1' WHERE id = ?", id);
        given(nlpIndexClient.getJobStatus("job-1")).willReturn(Optional.of(new JobStatus(
                "PROCESSING", null, null, null, null, null, null, null)));

        documentIndexService.pollOne(id);
        Document first = reload(id);
        assertThat(first.getIndexStatus()).isEqualTo(IndexStatus.PROCESSING);
        int versionAfterFirst = first.getVersion();

        documentIndexService.pollOne(id);
        documentIndexService.pollOne(id);

        // 화면이 들고 있던 version이 확인 주기마다 낡으면 수정·재교체가 409로 반복된다
        assertThat(reload(id).getVersion()).isEqualTo(versionAfterFirst);
    }

    @Test
    @DisplayName("교체한 파일에 글자가 없으면 파일은 새것으로 바꾸고 이전 색인을 비운 채 NO_TEXT로 둔다")
    void 글자가_없으면_파일만_바꾸고_색인을_비운다() {
        Long id = insertReplacing("스캔본");
        Long oldVersion = insertIndexVersion(id, 1, 7);
        insertChunk(id, oldVersion);
        jdbc.update("UPDATE documents SET current_index_version_id = ?, page_count = 7, "
                        + "index_status = 'PROCESSING', index_job_id = 'job-1' WHERE id = ?",
                oldVersion, id);
        flush();
        given(nlpIndexClient.getJobStatus("job-1")).willReturn(Optional.of(new JobStatus(
                "NO_TEXT", "글자가 없습니다", null, 0, 5, null, null, null)));

        documentIndexService.pollOne(id);

        Document document = reload(id);
        assertThat(document.getIndexStatus()).isEqualTo(IndexStatus.NO_TEXT);
        // 처음 등록한 스캔본처럼 파일은 열람된다. 대기 파일이 남지 않는다
        assertThat(document.getStoragePath()).isEqualTo("docs/new.pdf");
        assertThat(document.getFileName()).isEqualTo("new.pdf");
        assertThat(document.getFileHash()).isEqualTo("newhash");
        assertThat(document.getFileVersion()).isEqualTo(2);
        assertThat(document.getFileReplacedAt()).isNotNull();
        assertThat(document.hasPending()).isFalse();
        // 이전 판의 색인은 새 파일과 맞지 않아 검색에서 빠진다
        assertThat(document.getCurrentIndexVersionId()).isNull();
        assertThat(document.getPageCount()).isNull();
        assertThat(count("document_index_versions", id)).isZero();
        assertThat(count("document_chunks", id)).isZero();
        verify(documentFileCleanup).afterCommit("docs/old.pdf");
        // 다시 요청하지 않는다
        assertThat(documentIndexService.pendingRequestIds()).doesNotContain(id);
    }

    // =====================================================
    // 재시도
    // =====================================================

    @Test
    @DisplayName("실패하면 QUEUED로 두고 1분 뒤로 미룬다. 그전에는 다시 보내지 않는다")
    void 첫_실패는_1분_뒤로_미룬다() {
        Long id = insertReplacing("재시도 1");
        jdbc.update("UPDATE documents SET index_job_id = 'job-1' WHERE id = ?", id);
        given(nlpIndexClient.getJobStatus("job-1")).willReturn(failed());

        OffsetDateTime before = OffsetDateTime.now();
        documentIndexService.pollOne(id);

        Document document = reload(id);
        assertThat(document.getIndexStatus()).isEqualTo(IndexStatus.QUEUED);
        assertThat(document.getIndexJobId()).isNull();
        assertThat(document.getIndexAttempts()).isEqualTo(1);
        assertThat(document.getIndexNextAttemptAt())
                .isAfter(before.plusSeconds(55)).isBefore(before.plusSeconds(70));
        assertThat(documentIndexService.pendingRequestIds()).doesNotContain(id);
    }

    @Test
    @DisplayName("미룬 시각이 지나면 다시 요청 대상이 된다")
    void 시각이_지나면_다시_요청한다() {
        Long id = insertReplacing("재시도 시각");
        jdbc.update("UPDATE documents SET index_attempts = 1, "
                + "index_next_attempt_at = now() - interval '1 second' WHERE id = ?", id);

        assertThat(documentIndexService.pendingRequestIds()).contains(id);
    }

    @Test
    @DisplayName("두 번째 실패는 5분 뒤로, 세 번째 실패는 FAILED로 멈춘다")
    void 마지막_실패는_멈춘다() {
        Long id = insertReplacing("재시도 소진");
        given(nlpIndexClient.getJobStatus("job-1")).willReturn(failed());

        jdbc.update("UPDATE documents SET index_job_id = 'job-1', index_attempts = 1 "
                + "WHERE id = ?", id);
        OffsetDateTime before = OffsetDateTime.now();
        documentIndexService.pollOne(id);
        Document second = reload(id);
        assertThat(second.getIndexStatus()).isEqualTo(IndexStatus.QUEUED);
        assertThat(second.getIndexAttempts()).isEqualTo(2);
        assertThat(second.getIndexNextAttemptAt())
                .isAfter(before.plusSeconds(295)).isBefore(before.plusSeconds(310));

        jdbc.update("UPDATE documents SET index_job_id = 'job-1' WHERE id = ?", id);
        em.clear();
        documentIndexService.pollOne(id);

        Document last = reload(id);
        assertThat(last.getIndexStatus()).isEqualTo(IndexStatus.FAILED);
        // 파일은 남겨 둔다. 같은 파일로 다시 시도하거나 다른 파일로 교체할 수 있다
        assertThat(last.hasPending()).isTrue();
        assertThat(last.getStoragePath()).isEqualTo("docs/old.pdf");
    }

    @Test
    @DisplayName("NLP가 작업을 잃어도 재시도한다")
    void 작업을_잃어도_재시도한다() {
        Long id = insertReplacing("작업 분실");
        jdbc.update("UPDATE documents SET index_job_id = 'job-1' WHERE id = ?", id);
        given(nlpIndexClient.getJobStatus("job-1")).willReturn(Optional.empty());

        documentIndexService.pollOne(id);

        Document document = reload(id);
        assertThat(document.getIndexStatus()).isEqualTo(IndexStatus.QUEUED);
        assertThat(document.getIndexAttempts()).isEqualTo(1);
    }

    @Test
    @DisplayName("NLP에 닿지 못한 것은 실패로 세지 않는다")
    void 닿지_못한_것은_세지_않는다() {
        Long id = insertReplacing("연결 실패");
        jdbc.update("UPDATE documents SET index_job_id = 'job-1' WHERE id = ?", id);
        given(nlpIndexClient.getJobStatus("job-1")).willThrow(
                new NlpUnavailableException(new ResourceAccessException("연결 실패")));

        documentIndexService.pollOne(id);

        assertThat(reload(id).getIndexAttempts()).isZero();
    }

    @Test
    @DisplayName("다시 요청하기 전에 앞선 시도가 남긴 색인 행을 치우고 현재 색인은 남긴다")
    void 재시도_전에_남은_색인_행을_치운다() {
        Long id = insertReplacing("재시도 정리");
        Long current = insertIndexVersion(id, 1, 7);
        jdbc.update("UPDATE documents SET current_index_version_id = ?, page_count = 7, "
                + "index_attempts = 1, index_next_attempt_at = now() - interval '1 second' "
                + "WHERE id = ?", current, id);
        // 실패한 시도가 같은 file_version(2)으로 남긴 행
        Long leftover = insertIndexVersion(id, 2, 3);
        insertChunk(id, current);
        insertChunk(id, leftover);
        flush();
        given(nlpIndexClient.requestIndex(any())).willReturn(new IndexAccepted("job-2"));

        documentIndexService.requestOne(id);

        assertThat(count("document_index_versions", id)).isEqualTo(1);
        assertThat(count("document_chunks", id)).isEqualTo(1);
        Document document = reload(id);
        assertThat(document.getCurrentIndexVersionId()).isEqualTo(current);
        assertThat(document.getIndexJobId()).isEqualTo("job-2");
    }

    @Test
    @DisplayName("현재 색인이 없어도 다시 요청하기 전에 남은 색인 행을 모두 치운다")
    void 현재_색인이_없어도_남은_행을_치운다() {
        Long id = insertReplacing("재시도 정리 2");
        jdbc.update("UPDATE documents SET index_attempts = 1, "
                + "index_next_attempt_at = now() - interval '1 second' WHERE id = ?", id);
        Long leftover = insertIndexVersion(id, 2, 3);
        insertChunk(id, leftover);
        flush();
        given(nlpIndexClient.requestIndex(any())).willReturn(new IndexAccepted("job-2"));

        documentIndexService.requestOne(id);

        assertThat(count("document_index_versions", id)).isZero();
        assertThat(count("document_chunks", id)).isZero();
        assertThat(reload(id).getIndexJobId()).isEqualTo("job-2");
    }

    @Test
    @DisplayName("처음 요청할 때는 색인 행을 건드리지 않는다")
    void 처음_요청은_색인_행을_건드리지_않는다() {
        Long id = insertReplacing("첫 요청");
        Long version = insertIndexVersion(id, 1, 7);
        flush();
        given(nlpIndexClient.requestIndex(any())).willReturn(new IndexAccepted("job-1"));

        documentIndexService.requestOne(id);

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM document_index_versions WHERE id = ?",
                Integer.class, version)).isEqualTo(1);
    }

    @Test
    @DisplayName("재시도에 성공하면 횟수를 지우고 전환한다")
    void 재시도에_성공하면_전환한다() {
        Long id = insertReplacing("재시도 성공");
        jdbc.update("UPDATE documents SET index_job_id = 'job-1', index_attempts = 1 "
                + "WHERE id = ?", id);
        Long newVersion = insertIndexVersion(id, 2, 4);
        flush();
        given(nlpIndexClient.getJobStatus("job-1")).willReturn(ready(newVersion, 4));

        documentIndexService.pollOne(id);

        Document document = reload(id);
        assertThat(document.getIndexStatus()).isEqualTo(IndexStatus.READY);
        assertThat(document.getIndexAttempts()).isZero();
        assertThat(document.getIndexNextAttemptAt()).isNull();
        assertThat(document.getFileVersion()).isEqualTo(2);
    }

    // =====================================================
    // 도우미
    // =====================================================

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

    /** 이전 파일(docs/old.pdf, 1판)을 쓰는 중에 새 파일(docs/new.pdf, 2판)이 대기 중인 문서. */
    private Long insertReplacing(String title) {
        jdbc.update("""
                INSERT INTO documents
                    (business_id, title, document_type_id, effective_date, source_type,
                     storage_path, file_name, file_size, file_hash, file_version,
                     pending_storage_path, pending_file_name, pending_file_size,
                     pending_file_hash, pending_file_version,
                     index_status, active, created_by)
                VALUES (?, ?, ?, DATE '2026-11-01', 'FILE',
                        'docs/old.pdf', 'old.pdf', 100, 'oldhash', 1,
                        'docs/new.pdf', 'new.pdf', 200, 'newhash', 2,
                        'QUEUED', true,
                        (SELECT id FROM users WHERE email = 't-admin@example.com'))
                """, businessId(), title, typeId());
        return jdbc.queryForObject(
                "SELECT id FROM documents WHERE business_id = ? AND title = ?",
                Long.class, businessId(), title);
    }

    private Long insertIndexVersion(Long documentId, int fileVersion, int pageCount) {
        jdbc.update("""
                INSERT INTO document_index_versions
                    (document_id, file_version, embedding_model, embedding_model_revision,
                     embedding_dim, chunk_count, page_count, completed_at)
                VALUES (?, ?, 'test-model', 'r1', 384, 1, ?, now())
                """, documentId, fileVersion, pageCount);
        return jdbc.queryForObject(
                "SELECT id FROM document_index_versions WHERE document_id = ? AND file_version = ?",
                Long.class, documentId, fileVersion);
    }

    /** 구절 행. 벡터는 0으로 채운 384차원 값을 쓴다. */
    private void insertChunk(Long documentId, Long indexVersionId) {
        jdbc.update("""
                INSERT INTO document_chunks
                    (index_version_id, document_id, page_no, chunk_no, excerpt,
                     start_offset, end_offset, token_count, embedding)
                VALUES (?, ?, 1, 1, '예시 구절', 0, 5, 3,
                        array_fill(0::real, ARRAY[384])::vector)
                """, indexVersionId, documentId);
    }

    private Optional<JobStatus> ready(Long versionId, int pages) {
        return Optional.of(new JobStatus("READY", null, String.valueOf(versionId), 1, pages,
                "test-model", "r1", 384));
    }

    private Optional<JobStatus> failed() {
        return Optional.of(new JobStatus(
                "FAILED", "예시 실패", null, null, null, null, null, null));
    }

    private int count(String table, Long documentId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM " + table + " WHERE document_id = ?",
                Integer.class, documentId);
    }

    /** jdbc로 고친 값을 엔티티가 다시 읽도록 컨텍스트를 비운다. */
    private void flush() {
        em.flush();
        em.clear();
    }

    private Document reload(Long id) {
        em.flush();
        em.clear();
        return documentRepository.findById(id).orElseThrow();
    }
}