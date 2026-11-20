package com.axportal.document;

import com.axportal.document.domain.Document;
import com.axportal.document.index.NlpIndexClient;
import com.axportal.document.index.NlpUnavailableException;
import com.axportal.document.index.dto.IndexAccepted;
import com.axportal.document.index.dto.IndexRequest;
import com.axportal.document.index.dto.JobStatus;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 색인 요청과 상태 반영. 문서 하나가 한 트랜잭션이다.
 *
 * 하나가 깨져도 나머지는 진행해야 한다. 한 트랜잭션에 묶으면 제약 위반 하나가
 * 그 회차 전체를 되돌린다. 묶음을 찾는 것과 처리하는 것을 나눈 이유다.
 *
 * "작업을 찾을 수 없다"와 "NLP에 닿지 못했다"를 반드시 가른다. 전자는 다시 물어도
 * 같으므로 그 작업은 끝난 것으로 본다. 후자는 아무것도 바꾸지 않는다. 섞으면 NLP가 잠깐
 * 멈췄을 때 멀쩡한 문서가 전부 실패로 남는다.
 *
 * 색인이 실패하면 정해 둔 간격으로 다시 요청한다(명세 DOC06). 작업이 실패로 끝났거나
 * NLP가 작업을 잃은 경우가 대상이다. 색인 번호가 어긋나거나 모르는 상태 값처럼 다시
 * 해도 같은 결과인 경우는 바로 멈춘다.
 *
 * 교체 중인 문서(DOC06)는 새 색인이 READY가 될 때 파일과 색인을 한 번에 바꾼다.
 * 그전에는 이전 판이 검색과 열람에 계속 쓰인다. 새 파일에 글자가 없으면(NO_TEXT)
 * 파일은 바꾸고 색인은 비운다. 처음 등록한 스캔본과 같은 모양이다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentIndexService {

    private static final int BATCH = 50;
    /** "남길 색인 없음". id는 1부터 시작하므로 어떤 행과도 겹치지 않는다. */
    private static final long NO_INDEX = -1L;

    private final DocumentRepository documentRepository;
    private final NlpIndexClient nlpIndexClient;
    private final DocumentReferenceRepository documentReferenceRepository;
    private final DocumentFileCleanup documentFileCleanup;

    /**
     * 실패한 뒤 다시 요청하기까지의 간격(초). 값의 개수가 다시 요청하는 최대 횟수다.
     * 기본은 1분, 5분이라 처음 요청까지 합쳐 최대 세 번 시도한다. 비우면 다시 요청하지 않는다.
     */
    @Value("${app.document.index-retry-delays:60,300}")
    private List<Long> retryDelaySeconds;

    @Transactional(readOnly = true)
    public List<Long> pendingRequestIds() {
        return documentRepository.findPendingRequestIds(
                OffsetDateTime.now(), PageRequest.of(0, BATCH));
    }

    @Transactional(readOnly = true)
    public List<Long> runningIds() {
        return documentRepository.findRunningIds(PageRequest.of(0, BATCH));
    }

    /** 색인을 요청하고 받은 작업 번호를 적어 둔다. */
    @Transactional
    public void requestOne(Long documentId) {
        Document document = documentRepository.findById(documentId).orElse(null);
        if (document == null) {
            return;
        }
        if (document.getIndexAttempts() > 0) {
            // 다시 요청하는 경우다. 앞선 시도가 같은 file_version으로 남긴 색인 행이 있으면
            // (document_id, file_version) 유일 제약에 걸리므로 현재 색인만 남기고 치운다
            Long keep = keepVersionId(document);
            documentReferenceRepository.deleteChunksExcept(documentId, keep);
            documentReferenceRepository.deleteIndexVersionsExcept(documentId, keep);
        }
        IndexAccepted accepted;
        try {
            // 교체 중이면 새 파일이 대상이다. 현재 파일을 보내면 교체가 전환되지 않는다
            accepted = nlpIndexClient.requestIndex(new IndexRequest(
                    String.valueOf(document.getId()),
                    document.indexTargetVersion(),
                    document.indexTargetPath(),
                    document.indexTargetHash(),
                    document.indexTargetSize()));
        } catch (NlpUnavailableException e) {
            // 닿지 못한 것뿐이다. 상태를 그대로 두면 다음 회차가 다시 보낸다
            log.warn("색인 요청을 보내지 못했다 documentId={}", documentId);
            return;
        }
        if (accepted == null || accepted.jobId() == null || accepted.jobId().isBlank()) {
            log.warn("색인 요청에 작업 번호가 없다 documentId={}", documentId);
            return;
        }
        document.markIndexRequested(accepted.jobId());
        documentRepository.save(document);
    }

    /** 작업 상태를 묻고 문서에 반영한다. */
    @Transactional
    public void pollOne(Long documentId) {
        Document document = documentRepository.findById(documentId).orElse(null);
        if (document == null || document.getIndexJobId() == null) {
            return;
        }
        Optional<JobStatus> found;
        try {
            found = nlpIndexClient.getJobStatus(document.getIndexJobId());
        } catch (NlpUnavailableException e) {
            log.warn("색인 상태를 묻지 못했다 documentId={}", documentId);
            return;
        }
        if (found.isEmpty()) {
            // NLP가 그 작업을 모른다. 재시작으로 기록을 잃은 경우다. 다시 물어도 같으니
            // 이 작업은 접고 처음부터 다시 요청한다
            fail(document, "색인 작업을 찾을 수 없습니다.");
            documentRepository.save(document);
            return;
        }
        apply(document, found.get());
        documentRepository.save(document);
    }

    private void apply(Document document, JobStatus status) {
        String value = status.status() == null
                ? ""
                : status.status().trim().toUpperCase(Locale.ROOT);
        switch (value) {
            case "READY" -> ready(document, status);
            case "NO_TEXT" -> noText(document, status);
            case "FAILED" -> fail(document, status.message());
            case "PROCESSING" -> document.markIndexProcessing();
            case "QUEUED" -> {
                // 아직 시작 전이다. 그대로 두고 다음 회차에 다시 묻는다
            }
            // NLP가 모르는 값을 보냈다. 계속 물어도 달라지지 않으니 멈춘다
            default -> document.markIndexFailed("알 수 없는 색인 상태입니다: " + value);
        }
    }

    /**
     * 실패를 반영한다. 남은 재시도가 있으면 정해 둔 간격 뒤로 미루고, 없으면 멈춘다.
     *
     * 재시도 중에는 상태가 QUEUED로 남아 화면에 진행 중으로 보인다. 마지막 시도까지
     * 실패해야 FAILED가 된다.
     */
    private void fail(Document document, String message) {
        int done = document.getIndexAttempts();
        if (retryDelaySeconds != null && done < retryDelaySeconds.size()) {
            document.scheduleRetry(
                    OffsetDateTime.now().plusSeconds(retryDelaySeconds.get(done)), message);
            return;
        }
        document.markIndexFailed(message);
    }

    /**
     * 검색이 쓰는 색인을 새 판으로 바꾼다.
     *
     * 색인 번호가 그 문서의 것이 아니면 DB의 복합 외래키가 막는다. 남의 문서 구절이
     * 검색에 섞이는 것을 거기서 한 번 더 거른다. 막히면 실패로 적는다.
     */
    private void ready(Document document, JobStatus status) {
        Long versionId = indexVersionId(status.indexVersionId());
        if (versionId == null) {
            document.markIndexFailed("색인 번호를 받지 못했습니다.");
            return;
        }
        if (documentReferenceRepository.countIndexVersion(
                versionId, document.getId(), document.indexTargetVersion()) == 0) {
            // 다른 문서의 색인 번호이거나 같은 문서의 다른 판(이전 파일)의 색인 번호다.
            // 다른 문서의 번호를 그대로 적으면 커밋에서 외래키가 막고 롤백돼 상태가
            // RUNNING으로 남는다. 다시 물어도 같은 답이 오니 여기서 멈춘다
            document.markIndexFailed("색인 번호가 이 문서의 이 파일 것이 아닙니다.");
            return;
        }
        if (!document.hasPending()) {
            document.markIndexReady(versionId, status.pageCount());
            return;
        }
        promote(document, versionId, status.pageCount());
    }

    /**
     * 교체 중인 새 파일을 현재 파일로 올린다(명세 DOC06).
     *
     * 파일과 색인 포인터를 한 번에 바꾸고 flush한 뒤에 이전 색인을 지운다. 포인터가
     * 가리키는 행을 먼저 지우면 외래키에 걸린다. 현재 색인만 남기고 지우므로 실패한
     * 시도가 남긴 행도 함께 정리된다. 이전 파일은 커밋이 끝난 뒤에 지운다.
     */
    private void promote(Document document, Long versionId, Integer pageCount) {
        Long id = document.getId();
        String previousPath = document.promotePending(versionId, pageCount);
        documentRepository.saveAndFlush(document);
        documentReferenceRepository.deleteChunksExcept(id, versionId);
        documentReferenceRepository.deleteIndexVersionsExcept(id, versionId);
        if (previousPath != null) {
            documentFileCleanup.afterCommit(previousPath);
        }
    }

    /**
     * 글자가 없는 파일이다. 스캔본이라 검색에서 빠진다(명세 15절).
     *
     * 교체 중이면 새 파일을 현재 파일로 올린다. 처음 등록(DOC04)한 스캔본이 열람되는 것과
     * 같게 하고, 대기 파일이 디스크에 남지 않게 한다. 교체 중이 아니면 상태만 바꾼다.
     */
    private void noText(Document document, JobStatus status) {
        if (!document.hasPending()) {
            document.markIndexNoText(status.message());
            return;
        }
        Long id = document.getId();
        String previousPath = document.promotePendingNoText(status.message());
        // 포인터를 먼저 비워 flush해야 이전 색인 행을 지울 수 있다. 외래키에 CASCADE가 없다
        documentRepository.saveAndFlush(document);
        documentReferenceRepository.deleteChunksExcept(id, NO_INDEX);
        documentReferenceRepository.deleteIndexVersionsExcept(id, NO_INDEX);
        if (previousPath != null) {
            documentFileCleanup.afterCommit(previousPath);
        }
    }

    /** 남겨 둘 현재 색인 번호. 현재 색인이 없으면 어떤 행과도 겹치지 않는 값이다. */
    private static Long keepVersionId(Document document) {
        return document.getCurrentIndexVersionId() == null
                ? NO_INDEX : document.getCurrentIndexVersionId();
    }

    /** NLP가 형식을 정하므로 문자열로 받는다. 숫자가 아니면 쓸 수 없다. */
    private Long indexVersionId(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}