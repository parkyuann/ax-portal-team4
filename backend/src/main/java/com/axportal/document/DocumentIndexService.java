package com.axportal.document;

import com.axportal.document.domain.Document;
import com.axportal.document.index.NlpIndexClient;
import com.axportal.document.index.NlpUnavailableException;
import com.axportal.document.index.dto.IndexAccepted;
import com.axportal.document.index.dto.IndexRequest;
import com.axportal.document.index.dto.JobStatus;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
 * 같으므로 실패로 적고 멈춘다. 후자는 아무것도 바꾸지 않는다. 섞으면 NLP가 잠깐
 * 멈췄을 때 멀쩡한 문서가 전부 실패로 남는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentIndexService {

    private static final int BATCH = 50;

    private final DocumentRepository documentRepository;
    private final NlpIndexClient nlpIndexClient;
    private final DocumentReferenceRepository documentReferenceRepository;

    @Transactional(readOnly = true)
    public List<Long> pendingRequestIds() {
        return documentRepository.findPendingRequestIds(PageRequest.of(0, BATCH));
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
        IndexAccepted accepted;
        try {
            accepted = nlpIndexClient.requestIndex(new IndexRequest(
                    String.valueOf(document.getId()),
                    document.getFileVersion(),
                    document.getStoragePath(),
                    document.getFileHash(),
                    document.getFileSize()));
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
            // NLP가 그 작업을 모른다. 재시작으로 기록을 잃은 경우다. 다시 물어도 같다
            document.markIndexFailed("색인 작업을 찾을 수 없습니다.");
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
            case "NO_TEXT" -> document.markIndexNoText(status.message());
            case "FAILED" -> document.markIndexFailed(status.message());
            case "PROCESSING" -> document.markIndexProcessing();
            case "QUEUED" -> {
                // 아직 시작 전이다. 그대로 두고 다음 회차에 다시 묻는다
            }
            // NLP가 모르는 값을 보냈다. 계속 물어도 달라지지 않으니 멈춘다
            default -> document.markIndexFailed("알 수 없는 색인 상태입니다: " + value);
        }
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
        if (documentReferenceRepository.countIndexVersion(versionId, document.getId()) == 0) {
            // 다른 문서의 색인 번호다. 그대로 적으면 커밋에서 외래키가 막고 롤백돼
            // 상태가 RUNNING으로 남는다. 다시 물어도 같은 답이 오니 여기서 멈춘다
            document.markIndexFailed("색인 번호가 이 문서의 것이 아닙니다.");
            return;
        }
        document.markIndexReady(versionId, status.pageCount());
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