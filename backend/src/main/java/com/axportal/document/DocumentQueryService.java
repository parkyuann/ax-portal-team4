package com.axportal.document;

import com.axportal.common.dto.PageResponse;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.AdminGuard;
import com.axportal.common.security.BusinessAccessGuard;
import com.axportal.document.domain.Document;
import com.axportal.document.domain.SourceType;
import com.axportal.document.dto.DocumentResponse;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * DOC01 목록과 DOC02 상세. 활성 세션이면 누구나 부른다.
 *
 * 문서에는 조직도 영역도 없고 사업 하나로만 갈린다. 그래서 과정처럼 범위를 계산하지
 * 않고 "이 사람이 이 사업에 닿는가"만 본다. 그 판정은 분류 목록과 같은 BusinessAccessGuard다.
 *
 * 비활성 문서는 목록·상세·파일 열람에서 모두 뺀다(명세 DOC01). 명세 문장을 글자대로
 * 읽으면 관리자도 못 보는데, 그러면 상세를 못 열어 version을 알 수 없고 DOC05로
 * active=true를 보낼 수도 없어 되살릴 방법이 사라진다. 그래서 관리자에게만 연다.
 * 분류 목록이 관리자에게 비활성 사업을 열어 주는 것과 같은 규칙이고, 명세 문장은
 * 열람자 관점의 규칙으로 읽었다. 운영 측 확인이 필요한 자리다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DocumentQueryService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_Q_LENGTH = 200;

    private final DocumentRepository documentRepository;
    private final BusinessAccessGuard businessAccessGuard;
    private final AdminGuard adminGuard;
    private final DocumentEditions documentEditions;

    /** DOC01. businessId는 필수다. */
    public PageResponse<DocumentResponse> list(Long actorId, String businessId, String q,
                                               String typeId, int page, int size) {
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        Long business = queryId(businessId);
        businessAccessGuard.require(actorId, business);

        Page<Document> found = documentRepository.search(
                business,
                adminGuard.isGlobalAdmin(actorId),
                typeId == null ? null : queryId(typeId),
                keywordPattern(q),
                PageRequest.of(page - 1, size));

        Map<Long, DocumentEditions.State> states = documentEditions.states(
                found.getContent().stream().map(Document::getId).toList());
        return PageResponse.of(found, found.getContent().stream()
                .map(document -> toResponse(document, states.get(document.getId())))
                .toList());
    }

    /** DOC02. 경로로 직접 들어와도 검사한다. */
    public DocumentResponse get(Long actorId, String documentId) {
        Document document = documentRepository.findById(pathId(documentId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        requireVisible(actorId, document);
        return describe(document);
    }

    /**
     * 파일 열람(DOC03)과 뒤에 붙는 화면도 같은 판정을 쓴다.
     *
     * 사업 밖은 403, 비활성은 404다. 비활성은 "없는 것으로 친다"는 규칙이라
     * 403으로 두면 그 문서가 있다는 사실이 새어 나간다.
     */
    public void requireVisible(Long actorId, Document document) {
        businessAccessGuard.require(actorId, document.getBusinessId());
        if (!document.isActive() && !adminGuard.isGlobalAdmin(actorId)) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
    }

    /**
     * DOC03 파일 내려받기 전에 볼 것.
     *
     * LINK 문서는 409다. 애초에 파일 문서가 아니다.
     * DOC08로 내용을 지운 문서는 404다. 파일 문서였으나 내용이 없는 상태라 구분된다.
     */
    public Document requireFile(Long actorId, String documentId) {
        Document document = documentRepository.findById(pathId(documentId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        requireVisible(actorId, document);
        if (document.getSourceType() == SourceType.LINK) {
            throw new ApiException(ErrorCode.NOT_FILE_DOCUMENT);
        }
        if (!document.hasFile()) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        return document;
    }

    /** 다른 서비스가 만든 문서를 그대로 응답으로 바꿀 때 쓴다. */
    public DocumentResponse describe(Document document) {
        return toResponse(document, documentEditions.states(List.of(document.getId())).get(document.getId()));
    }

    private DocumentResponse toResponse(Document d, DocumentEditions.State editionState) {
        return new DocumentResponse(
                String.valueOf(d.getId()),
                String.valueOf(d.getBusinessId()),
                d.getTitle(),
                String.valueOf(d.getTypeId()),
                d.getEffectiveDate(),
                d.getSourceType(),
                d.getUrl(),
                d.getFileName(),
                d.getFileSize(),
                d.getPageCount(),
                d.getIndexStatus(),
                d.getFileReplacedAt(),
                d.getFileRemovedAt(),
                d.isActive(),
                d.getVersion(),
                d.getCreatedAt(),
                editionState);
    }

    /**
     * 찾을 말을 소문자 LIKE 패턴으로 바꾼다.
     *
     * 쿼리에서 concat으로 붙이지 않는 이유는 값이 null일 때 그 파라미터의 타입이
     * 정해지지 않아서다. Postgres가 bytea로 읽고 lower()에 넣을 수 없다고 거부한다.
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

    /** 쿼리 파라미터와 경로 변수는 400이다(명세 1.3). */
    private Long queryId(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException | NullPointerException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }

    private Long pathId(String value) {
        return queryId(value);
    }
}
