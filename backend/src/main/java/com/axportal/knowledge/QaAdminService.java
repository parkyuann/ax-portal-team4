package com.axportal.knowledge;

import com.axportal.common.audit.AuditLog;
import com.axportal.common.audit.AuditLogRepository;
import com.axportal.common.dto.PageResponse;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.AdminGuard;
import com.axportal.common.security.BusinessAccessGuard;
import com.axportal.document.DocumentRepository;
import com.axportal.document.domain.Document;
import com.axportal.knowledge.NlpKnowledgeClient.NlpKnowledgeException;
import com.axportal.knowledge.NlpKnowledgeClient.QaIndexEntry;
import com.axportal.knowledge.domain.QaItem;
import com.axportal.knowledge.dto.QaPatchRequest;
import com.axportal.knowledge.dto.QaResponse;
import com.axportal.knowledge.dto.QaWriteRequest;
import com.axportal.lookup.BusinessRepository;
import com.axportal.lookup.domain.Business;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * NLP07~NLP09. 지식 답변(Q&A)의 조회와 등록·수정. 전부 관리자 전용이다.
 *
 * 삭제 API는 없다. 의도가 이 행을 참조하고 있어 active=false로 내린다.
 *
 * 저장과 검색 색인은 한 트랜잭션이다. 명세가 "등록 성공은 검색 가능까지 반영된
 * 상태"라고 정해서, 색인에 실패하면 저장도 되돌리고 503으로 알린다. NLP에는 반영됐는데
 * 이쪽 커밋이 실패하는 경우는 남는다. 색인이 upsert라 같은 요청을 다시 보내면 맞춰지고,
 * 검색은 Spring이 한 번 더 현재 값을 확인하므로 그대로 둔다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class QaAdminService {

    private final QaItemRepository qaRepository;
    private final BusinessRepository businessRepository;
    private final DocumentRepository documentRepository;
    private final AuditLogRepository auditLogRepository;
    private final NlpKnowledgeClient nlpKnowledgeClient;
    private final AdminGuard adminGuard;
    private final BusinessAccessGuard businessAccessGuard;

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_Q_LENGTH = 200;

    /** NLP07 목록. */
    @Transactional(readOnly = true)
    public PageResponse<QaResponse> list(Long actorId, String businessId, String q,
                                         int page, int size) {
        adminGuard.require(actorId);
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        Long id = queryId(businessId);
        businessAccessGuard.require(actorId, id);

        Page<QaItem> found = qaRepository.search(id, keywordPattern(q),
                PageRequest.of(page - 1, size));

        return PageResponse.of(found, found.getContent().stream()
                .map(this::toResponse)
                .toList());
    }

    /** NLP08 등록. */
    public QaResponse create(Long actorId, QaWriteRequest request) {
        adminGuard.require(actorId);

        Long businessId = requireActiveBusiness(request.businessId());
        String key = normalizeKey(request.key());
        if (qaRepository.existsByBusinessIdAndQaKey(businessId, key)) {
            throw new ApiException(ErrorCode.QA_KEY_EXISTS);
        }

        Long documentId = bodyId(request.documentId());
        requireSource(businessId, documentId, request.page(), true);

        QaItem item = QaItem.create(
                businessId,
                key,
                request.question().trim(),
                request.answer().trim(),
                documentId,
                request.page(),
                request.active() == null || request.active());

        try {
            qaRepository.saveAndFlush(item);
        } catch (DataIntegrityViolationException e) {
            // 키와 문서는 위에서 봤다. 남는 것은 같은 키를 동시에 넣은 경우뿐이다
            throw new ApiException(ErrorCode.QA_KEY_EXISTS);
        }

        syncIndex(item);
        auditLogRepository.save(AuditLog.of(item.getBusinessId(), "QA_CREATE", "QA_ITEM",
                String.valueOf(item.getId()), actorId));
        return toResponse(item);
    }

    /** NLP09 수정. 보내지 않은 필드는 그대로 둔다. */
    public QaResponse update(Long actorId, String qaId, QaPatchRequest request) {
        adminGuard.require(actorId);

        QaItem item = find(qaId);
        requireVersion(item.getVersion(), request.getVersion());

        // 활성 상태는 전후 값을 남기고, 질문과 답변 본문은 기록하지 않는다.
        List<String> changed = new ArrayList<>();
        Map<String, String> auditChanges = new HashMap<>();

        // 같은 값을 다시 보낸 것은 바뀐 것으로 치지 않는다
        if (request.getQuestion() != null
                && !request.getQuestion().trim().equals(item.getQuestion())) {
            item.changeQuestion(request.getQuestion().trim());
            changed.add("question");
        }
        if (request.getAnswer() != null
                && !request.getAnswer().trim().equals(item.getAnswer())) {
            item.changeAnswer(request.getAnswer().trim());
            changed.add("answer");
        }
        applySource(item, request, changed);
        if (request.getActive() != null && request.getActive() != item.isActive()) {
            auditChanges.put("activeBefore", String.valueOf(item.isActive()));
            item.changeActive(request.getActive());
            auditChanges.put("activeAfter", String.valueOf(item.isActive()));
        }

        // 바뀐 것이 없으면 저장도 색인도 감사 기록도 하지 않는다. 낡은 폼이 같은 값을
        // 그대로 다시 보내는 경우다. 색인은 NLP를 부르는 비용이 든다
        if (changed.isEmpty() && auditChanges.isEmpty()) {
            return toResponse(item);
        }

        try {
            qaRepository.saveAndFlush(item);
        } catch (DataIntegrityViolationException e) {
            // 문서는 위에서 봤다. 검사 뒤에 문서 행이 사라진 경우뿐이다
            throw documentNotFound();
        }

        syncIndex(item);
        if (!changed.isEmpty()) {
            auditChanges.put("fields", String.join(",", changed));
        }
        auditLogRepository.save(AuditLog.of(item.getBusinessId(), "QA_UPDATE", "QA_ITEM",
                String.valueOf(item.getId()), actorId, auditChanges));
        return toResponse(item);
    }

    /**
     * 문서와 쪽을 함께 적용한다.
     *
     * 같은 문서를 다시 보내면 활성·사업 검사를 건너뛴다. 문서를 내린 뒤에 이름이나
     * 답변을 고치려는데 수정 폼이 기존 documentId를 함께 보내면, 그 수정까지
     * 비활성 문서라는 이유로 막힌다. 문서가 바뀔 때와 쪽이 바뀔 때만 본다.
     */
    private void applySource(QaItem item, QaPatchRequest request, List<String> changed) {
        Long documentId = request.isDocumentIdPresent()
                ? bodyId(request.getDocumentId()) : item.getDocumentId();
        Integer page = request.isPagePresent() ? request.getPage() : item.getPageNo();

        boolean documentChanged = !Objects.equals(documentId, item.getDocumentId());
        boolean pageChanged = !Objects.equals(page, item.getPageNo());
        if (!documentChanged && !pageChanged) {
            return;
        }

        if (documentChanged) {
            requireSource(item.getBusinessId(), documentId, page, true);
            changed.add("documentId");
        } else {
            requireSource(item.getBusinessId(), documentId, page, false);
        }
        if (pageChanged) {
            changed.add("page");
        }
        item.changeSource(documentId, page);
    }

    /**
     * 근거 문서와 쪽을 본다(명세 NLP08).
     *
     * 문서는 같은 사업이고 쓸 수 있는 상태여야 한다. 남의 사업 문서와 없는 문서는 같은
     * 오류로 돌려 존재 여부를 알려 주지 않는다. checkActive가 false면 활성 여부는 보지
     * 않는다. 쪽만 바꾸는 수정이 그렇다.
     *
     * 문서가 없으면 쪽도 없어야 한다. 쪽수를 아는 문서만 쪽을 붙일 수 있다. 링크 문서나
     * 색인 전 문서는 쪽수가 비어 있어 범위를 확인할 수 없으므로 거부한다.
     */
    private void requireSource(Long businessId, Long documentId, Integer page,
                               boolean checkActive) {
        if (documentId == null) {
            if (page != null) {
                throw fieldError("page", "NO_DOCUMENT", "문서가 없으면 쪽을 지정할 수 없습니다.");
            }
            return;
        }

        Document document = documentRepository.findById(documentId)
                .filter(d -> d.getBusinessId().equals(businessId))
                .orElseThrow(this::documentNotFound);
        if (checkActive && !document.isActive()) {
            throw fieldError("documentId", "INACTIVE", "사용하지 않는 문서입니다.");
        }

        if (page == null) {
            return;
        }
        Integer pageCount = document.getPageCount();
        if (pageCount == null) {
            throw fieldError("page", "PAGE_COUNT_UNKNOWN", "문서의 쪽수를 알 수 없어 쪽을 지정할 수 없습니다.");
        }
        if (page < 1 || page > pageCount) {
            throw fieldError("page", "OUT_OF_RANGE", "문서의 쪽수를 벗어났습니다.");
        }
    }

    /**
     * 검색 색인에 맞춘다. 실패하면 503으로 올려 저장을 되돌린다.
     *
     * 비활성이면 active=false로 보내 검색에서 빠지게 한다.
     */
    private void syncIndex(QaItem item) {
        try {
            nlpKnowledgeClient.syncQa(new QaIndexEntry(
                    item.getId(), item.getBusinessId(), item.getQaKey(),
                    item.getQuestion(), item.getAnswer(),
                    item.getDocumentId(), item.getPageNo(), item.isActive()));
        } catch (NlpKnowledgeException e) {
            log.warn("Q&A 색인에 실패했습니다. id={}", item.getId(), e);
            throw new ApiException(ErrorCode.INDEX_UPDATE_FAILED);
        }
    }

    private QaItem find(String qaId) {
        return qaRepository.findById(queryId(qaId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }

    /** 비활성 사업 아래에는 만들 수 없다. 템플릿 등록과 같은 규칙이다. */
    private Long requireActiveBusiness(String businessId) {
        Long id = bodyId(businessId);
        businessRepository.findById(id)
                .filter(Business::isActive)
                .orElseThrow(() -> fieldError("businessId", "NOT_FOUND", "사업을 찾을 수 없습니다."));
        return id;
    }

    private void requireVersion(int current, int requested) {
        if (current != requested) {
            throw new ApiException(ErrorCode.VERSION_CONFLICT);
        }
    }

    /**
     * 키를 대문자로 맞춘다.
     *
     * 유일 제약이 대소문자를 구분해서, 그대로 두면 한 사업에 FAQ-1과 faq-1이 둘 다
     * 들어간다. 가져오기가 이 값으로 기존 행을 찾으므로 같은 Q&A가 두 줄이 된다.
     * 템플릿 키와 같은 규칙이다. 명세에 키 형식 규정이 없어 여기서 정한 값이다.
     * 터키어 로캘에서 i가 İ로 올라가는 것을 피하려고 Locale.ROOT를 쓴다.
     */
    private String normalizeKey(String key) {
        return key.trim().toUpperCase(Locale.ROOT);
    }

    private ApiException documentNotFound() {
        return fieldError("documentId", "NOT_FOUND", "문서를 찾을 수 없습니다.");
    }

    private ApiException fieldError(String field, String code, String message) {
        return new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                new ApiException.FieldError(field, code, message)));
    }

    /**
     * 찾을 말을 소문자 LIKE 패턴으로 바꾼다. 쿼리에서 붙이지 않는 이유는
     * 템플릿 목록(TPL01)과 같다.
     */
    private String keywordPattern(String q) {
        if (q == null) {
            return null;
        }
        String trimmed = q.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_Q_LENGTH) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        return "%" + trimmed.toLowerCase(Locale.ROOT) + "%";
    }

    /** 쿼리 파라미터와 경로 변수는 400, 요청 본문은 422다(명세 1.3). */
    private Long queryId(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }

    private Long bodyId(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }
    }

    private QaResponse toResponse(QaItem q) {
        return new QaResponse(
                String.valueOf(q.getId()),
                String.valueOf(q.getBusinessId()),
                q.getQaKey(),
                q.getQuestion(),
                q.getAnswer(),
                q.getDocumentId() == null ? null : String.valueOf(q.getDocumentId()),
                q.getPageNo(),
                q.isActive(),
                q.getVersion());
    }
}
