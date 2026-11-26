package com.axportal.document;

import com.axportal.common.audit.AuditLog;
import com.axportal.common.audit.AuditLogRepository;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.AdminGuard;
import com.axportal.common.security.BusinessAccessGuard;
import com.axportal.document.domain.DeleteReason;
import com.axportal.document.domain.Document;
import com.axportal.document.domain.IndexStatus;
import com.axportal.document.domain.SourceType;
import com.axportal.document.dto.DocumentPatchRequest;
import com.axportal.document.dto.DocumentResponse;
import com.axportal.lookup.DocumentTypeRepository;
import com.axportal.lookup.domain.DocumentType;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * DOC04 문서 등록과 DOC05~DOC08. 관리자 전용이다.
 *
 * 경로가 /api/admin으로 시작하지만 SecurityConfig는 anyRequest().authenticated()만
 * 걸어 접두사로 관리자를 가려내지 않는다. 그래서 서비스에서 직접 검사한다.
 *
 * FILE과 LINK 중 하나만 받는다. 둘 다 보내거나 둘 다 비우면 422다.
 * 외부 주소는 서버가 내려받지 않는다(명세 DOC04 "외부 URL 서버 임의 fetch 금지").
 */
@Service
@RequiredArgsConstructor
@Transactional
public class DocumentAdminService {

    /** 명세 DOC04의 제안값이다. 17절이 잠정값으로 두고 있어 바뀔 수 있다. */
    private static final long MAX_FILE_SIZE = 20L * 1024 * 1024;

    /** 같은 파일을 다시 올려도 교체하지 않는 색인 상태. 끝났거나 진행 중이다. */
    private static final Set<IndexStatus> SAME_FILE_SKIP =
            Set.of(IndexStatus.READY, IndexStatus.QUEUED, IndexStatus.PROCESSING);

    /** PDF는 %PDF- 로 시작한다. Content-Type만 보면 이름만 바꾼 파일이 통과한다. */
    private static final byte[] PDF_SIGNATURE = {0x25, 0x50, 0x44, 0x46, 0x2D};

    private static final int MAX_TITLE_LENGTH = 200;
    private static final int MAX_URL_LENGTH = 2000;
    private static final int MAX_FILE_NAME_LENGTH = 255;

    private final DocumentRepository documentRepository;
    private final AuditLogRepository auditLogRepository;
    private final DocumentTypeRepository documentTypeRepository;
    private final DocumentStorage documentStorage;
    private final DocumentFileCleanup documentFileCleanup;
    private final DocumentQueryService documentQueryService;
    private final BusinessAccessGuard businessAccessGuard;
    private final AdminGuard adminGuard;
    private final DocumentReferenceRepository documentReferenceRepository;
    private final DocumentEditions documentEditions;

    public DocumentResponse create(Long actorId, String businessId, String title, String typeId,
                                   String effectiveDate, String sourceType,
                                   MultipartFile file, String url) {
        adminGuard.require(actorId);

        Long business = bodyId(businessId, "businessId");
        businessAccessGuard.require(actorId, business);

        String name = requireTitle(title);
        Long type = requireTypeOfBusiness(typeId, business);
        LocalDate effective = requireDate(effectiveDate);
        SourceType source = requireSourceType(sourceType);

        Document document = source == SourceType.FILE
                ? fromFile(business, name, type, effective, file, url, actorId)
                : fromLink(business, name, type, effective, file, url, actorId);

        documentRepository.saveAndFlush(document);
        audit("DOCUMENT_CREATE", document.getBusinessId(), document.getId(), actorId);
        return documentQueryService.describe(document);
    }

    /**
     * DOC05 메타데이터 수정과 비활성화.
     *
     * 보내지 않은 필드는 그대로 둔다. 내용이 개정된 문서는 여기서 고치는 것이 아니라
     * DOC04로 새로 등록하고 이 API로 기존 문서를 내린다. 시행일별 이력을 남기기
     * 위해서다(명세 DOC06). 파일만 바로잡는 것은 DOC06이다.
     */
    public DocumentResponse update(Long actorId, String documentId, DocumentPatchRequest request) {
        adminGuard.require(actorId);

        Document document = documentRepository.findById(pathId(documentId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        businessAccessGuard.require(actorId, document.getBusinessId());
        requireVersion(document.getVersion(), request.version());

        if (request.title() != null) {
            document.changeTitle(requireTitle(request.title()));
        }
        if (request.typeId() != null) {
            document.changeType(requireTypeOfBusiness(request.typeId(), document.getBusinessId()));
        }
        if (request.effectiveDate() != null) {
            LocalDate date = requireDate(request.effectiveDate());
            documentEditions.validateDate(document.getId(), date);
            document.changeEffectiveDate(date);
        }
        if (request.active() != null) {
            document.changeActive(request.active());
        }

        documentRepository.saveAndFlush(document);
        audit("DOCUMENT_UPDATE", document.getBusinessId(), document.getId(), actorId);
        return documentQueryService.describe(document);
    }

    /**
     * DOC06 파일 교체. 잘못 올린 파일이나 오타를 바로잡는 용도다.
     *
     * 현재 파일과 색인은 그대로 두고 새 파일을 교체 대기로 둔다. 새 색인이 READY가 되는
     * 순간 색인 서비스가 파일과 색인을 한 번에 바꾼다(DocumentIndexService). 그전에는
     * 검색과 열람이 이전 판을 쓰므로 두 판이 섞여 보이는 구간이 없다. 그래서 이 응답의
     * 파일 이름·크기·fileReplacedAt은 아직 이전 판의 값이다.
     *
     * 내려둔(비활성) 문서는 404다. 되살린 뒤 교체한다.
     *
     * 이미 대기 중인 새 파일이 있으면 대체한다. 실패해서 멈춘 문서를 다른 파일로 다시
     * 시도하는 길이다. 이전 대기 파일은 커밋 뒤에 지운다. DOC08로 파일을 지운 문서는
     * 이전 판이 없어 대기 없이 바로 현재 파일이 된다.
     *
     * 파일 세대 번호는 한 번 쓴 번호를 다시 쓰지 않는다. 색인 행이 (document_id,
     * file_version)이 유일하고, 실패한 시도가 남긴 행이 있을 수 있어서다.
     *
     * 올린 파일의 해시가 지금 쓰거나 색인 중인 파일과 같으면 아무것도 바꾸지 않고 현재
     * 상태를 그대로 돌려준다. 색인과 감사 로그도 만들지 않는다.
     *
     * 감사 로그에는 이전·새 파일의 해시와 크기만 남긴다. 파일 이름에는 개인정보가 들어갈
     * 수 있어 넣지 않는다.
     */
    public DocumentResponse replaceFile(Long actorId, String documentId, MultipartFile file,
                                        String version) {
        adminGuard.require(actorId);

        Document document = documentRepository.findById(pathId(documentId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        businessAccessGuard.require(actorId, document.getBusinessId());
        // 내려둔 문서는 교체하지 않는다. 먼저 DOC05로 되살린 뒤 교체한다
        if (!document.isActive()) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        if (document.getSourceType() != SourceType.FILE) {
            throw new ApiException(ErrorCode.NOT_FILE_DOCUMENT);
        }
        requireVersion(document.getVersion(), requireVersionValue(version));

        if (file == null || file.isEmpty()) {
            throw invalid("file", "REQUIRED", "파일을 올려 주세요.");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new ApiException(ErrorCode.FILE_TOO_LARGE);
        }
        byte[] content = read(file);
        requirePdf(file.getContentType(), content);

        // 이미 쓰는 파일이거나 색인 중인 파일과 같으면 바꿀 것이 없다. 색인을 다시 돌리지 않는다.
        // 색인이 실패했거나 글자가 없어 멈춘 상태면 같은 파일을 다시 올려 재시도할 수 있게 둔다
        if (sha256(content).equals(document.indexTargetHash())
                && SAME_FILE_SKIP.contains(document.getIndexStatus())) {
            return documentQueryService.describe(document);
        }

        Long id = document.getId();
        String previousHash = document.getFileHash();
        Long previousSize = document.getFileSize();
        String previousPending = document.getPendingStoragePath();
        int newVersion = nextFileVersion(document);

        DocumentStorage.Stored stored = documentStorage.save(document.getBusinessId(), content);
        documentFileCleanup.ifRolledBack(stored.path());

        if (document.hasFile()) {
            document.stageReplacement(stored.path(), fileName(file), stored.size(),
                    stored.hash(), newVersion);
        } else {
            document.restoreFile(stored.path(), fileName(file), stored.size(),
                    stored.hash(), newVersion);
        }
        documentRepository.saveAndFlush(document);

        // 현재 색인만 남긴다. 이전 대기 파일의 시도가 남긴 행을 여기서 치운다
        Long keep = document.getCurrentIndexVersionId() == null
                ? -1L : document.getCurrentIndexVersionId();
        documentReferenceRepository.deleteChunksExcept(id, keep);
        documentReferenceRepository.deleteIndexVersionsExcept(id, keep);

        Map<String, String> changes = new LinkedHashMap<>();
        if (previousHash != null) {
            changes.put("oldFileHash", previousHash);
        }
        if (previousSize != null) {
            changes.put("oldFileSize", String.valueOf(previousSize));
        }
        changes.put("newFileHash", stored.hash());
        changes.put("newFileSize", String.valueOf(stored.size()));
        auditLogRepository.save(AuditLog.of(document.getBusinessId(), "DOCUMENT_FILE_REPLACE", "DOCUMENT",
                String.valueOf(id), actorId, changes));

        if (previousPending != null) {
            documentFileCleanup.afterCommit(previousPending);
        }
        return documentQueryService.describe(document);
    }

    /**
     * DOC07 문서 삭제. 참조가 하나라도 있으면 지우지 않는다.
     *
     * 메타데이터, 추출한 본문과 색인 결과, 저장된 파일을 모두 없앤다. 개인정보가
     * 들어간 문서를 걷어내는 용도라 흔적을 남기지 않는 것이 목적이다.
     */
    public void delete(Long actorId, String documentId, String reason) {
        adminGuard.require(actorId);
        DeleteReason parsed = requireReason(reason);

        Document document = documentRepository.findById(pathId(documentId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        businessAccessGuard.require(actorId, document.getBusinessId());
        requireNoReference(document.getId());
        if (documentEditions.linked(document.getId())) {
            throw new ApiException(ErrorCode.DOCUMENT_IN_USE);
        }

        Long id = document.getId();
        String path = document.getStoragePath();
        String pendingPath = document.getPendingStoragePath();

        // 색인 포인터를 먼저 끊고 flush한다. documents.current_index_version_id에는
        // CASCADE가 없어 가리키는 채로 색인 판을 지우면 외래키에 걸린다
        document.clearIndex();
        documentRepository.saveAndFlush(document);
        documentReferenceRepository.deleteChunks(id);
        documentReferenceRepository.deleteIndexVersions(id);
        documentRepository.delete(document);
        documentRepository.flush();

        audit("DOCUMENT_DELETE", document.getBusinessId(), id, actorId, parsed);

        if (path != null) {
            documentFileCleanup.afterCommit(path);
        }
        // 교체 중이던 새 파일도 함께 지운다. 행이 없어지면 가리킬 곳이 없다
        if (pendingPath != null) {
            documentFileCleanup.afterCommit(pendingPath);
        }
    }

    /**
     * DOC08 파일 제거. 문서 행과 메타데이터는 남고 파일과 색인만 사라진다.
     *
     * 참조가 있어도 부를 수 있다. 템플릿이 가리키는 문서라도 올린 파일이 잘못됐으면
     * 걷어내야 해서다. 두 번 불러도 204다.
     */
    public void removeFile(Long actorId, String documentId, String reason) {
        adminGuard.require(actorId);
        DeleteReason parsed = requireReason(reason);

        Document document = documentRepository.findById(pathId(documentId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        businessAccessGuard.require(actorId, document.getBusinessId());
        if (document.getSourceType() != SourceType.FILE) {
            throw new ApiException(ErrorCode.NOT_FILE_DOCUMENT);
        }

        String path = document.getStoragePath();
        if (path == null) {
            // 이미 지운 문서다. 멱등하게 둔다(명세 DOC08)
            return;
        }

        Long id = document.getId();
        // removeFile()이 대기 값을 비우므로 지울 경로를 먼저 읽어 둔다
        String pendingPath = document.getPendingStoragePath();
        document.removeFile();
        documentRepository.saveAndFlush(document);
        documentReferenceRepository.deleteChunks(id);
        documentReferenceRepository.deleteIndexVersions(id);

        audit("DOCUMENT_FILE_PURGE", document.getBusinessId(), id, actorId, parsed);
        documentFileCleanup.afterCommit(path);
        // 아직 전환되지 않은 새 파일과 그 색인도 함께 제거한다(명세 DOC08)
        if (pendingPath != null) {
            documentFileCleanup.afterCommit(pendingPath);
        }
    }

    // =====================================================
    // 참조 확인
    // =====================================================

    /**
     * 이 문서를 가리키는 곳이 있는지 본다. 하나라도 있으면 409다.
     *
     * 종류별로 한 항목씩 담아 돌려준다. 관리자가 어디를 먼저 정리해야 하는지
     * 알 수 있어야 해서다(명세 DOC07).
     */
    private void requireNoReference(Long documentId) {
        List<ApiException.FieldError> refs = new ArrayList<>();

        long templates = documentReferenceRepository.countTemplates(documentId);
        if (templates > 0) {
            addReference(refs, "templates", "템플릿", templates,
                    documentReferenceRepository.templateNames(documentId));
        }
        long tasks = documentReferenceRepository.countTasks(documentId);
        if (tasks > 0) {
            // 할 일은 템플릿에서 복사된 값이라 관리자가 화면에서 끊을 수 없다.
            // 이름을 줘도 할 수 있는 일이 없어 건수만 알린다(명세 DOC07)
            refs.add(new ApiException.FieldError("tasks", "IN_USE",
                    "이 문서를 쓰는 할 일이 " + tasks + "건 있습니다."));
        }
        long qaItems = documentReferenceRepository.countQaItems(documentId);
        if (qaItems > 0) {
            addReference(refs, "qaItems", "Q&A", qaItems,
                    documentReferenceRepository.qaQuestions(documentId));
        }
        long intents = documentReferenceRepository.countIntents(documentId);
        if (intents > 0) {
            addReference(refs, "intents", "의도", intents,
                    documentReferenceRepository.intentNames(documentId));
        }

        if (!refs.isEmpty()) {
            throw new ApiException(ErrorCode.DOCUMENT_IN_USE, refs);
        }
    }

    /** 이름은 20건까지만 온다. 나머지는 건수로 적는다. */
    private void addReference(List<ApiException.FieldError> refs, String field, String label,
                              long count, List<String> names) {
        StringBuilder message = new StringBuilder(label)
                .append(" ").append(count).append("건에서 쓰고 있습니다");
        if (!names.isEmpty()) {
            message.append(": ").append(String.join(", ", names));
            if (count > names.size()) {
                message.append(" 외 ").append(count - names.size()).append("건");
            }
        }
        message.append(".");
        refs.add(new ApiException.FieldError(field, "IN_USE", message.toString()));
    }

    /**
     * 삭제 사유는 필수이고 정해진 값만 받는다. 틀리면 422다(명세 DOC07).
     *
     * 자유 입력을 받지 않는다. 감사 로그에 남는 값이라 거기에 개인정보가 섞이면
     * 지우려던 것을 오히려 다른 표에 적는 셈이 된다.
     */
    private DeleteReason requireReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw invalid("reason", "REQUIRED", "삭제 사유를 선택해 주세요.");
        }
        try {
            return DeleteReason.valueOf(reason.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw invalid("reason", "INVALID", "삭제 사유를 확인해 주세요.");
        }
    }

    // =====================================================
    // 출처별 만들기
    // =====================================================

    private Document fromFile(Long business, String title, Long typeId, LocalDate effective,
                              MultipartFile file, String url, Long actorId) {
        if (url != null && !url.isBlank()) {
            throw invalid("url", "NOT_APPLICABLE", "파일 문서에는 주소를 함께 보낼 수 없습니다.");
        }
        if (file == null || file.isEmpty()) {
            throw invalid("file", "REQUIRED", "파일을 올려 주세요.");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new ApiException(ErrorCode.FILE_TOO_LARGE);
        }

        byte[] content = read(file);
        requirePdf(file.getContentType(), content);

        DocumentStorage.Stored stored = documentStorage.save(business, content);
        documentFileCleanup.ifRolledBack(stored.path());
        return Document.file(business, title, typeId, effective,
                stored.path(), fileName(file), stored.size(), stored.hash(), actorId);
    }

    private Document fromLink(Long business, String title, Long typeId, LocalDate effective,
                              MultipartFile file, String url, Long actorId) {
        if (file != null && !file.isEmpty()) {
            throw invalid("file", "NOT_APPLICABLE", "링크 문서에는 파일을 함께 보낼 수 없습니다.");
        }
        if (url == null || url.isBlank()) {
            throw invalid("url", "REQUIRED", "주소를 입력해 주세요.");
        }
        String trimmed = url.trim();
        if (trimmed.length() > MAX_URL_LENGTH) {
            throw invalid("url", "TOO_LONG", "주소가 너무 깁니다.");
        }
        // http를 받으면 사내망 밖으로 평문 요청이 나간다. 명세도 HTTPS로 적고 있다
        if (!trimmed.toLowerCase(Locale.ROOT).startsWith("https://")) {
            throw invalid("url", "INVALID", "https 주소만 등록할 수 있습니다.");
        }
        return Document.link(business, title, typeId, effective, trimmed, actorId);
    }

    // =====================================================
    // 검사
    // =====================================================

    /**
     * PDF인지 본다.
     *
     * Content-Type은 보내는 쪽이 정하는 값이라 믿을 수 없다. 앞 다섯 바이트까지 본다.
     * 둘 중 하나라도 어긋나면 415다. 내용을 더 파고들지는 않는다. 깨진 PDF는 색인에서
     * 걸러지고, 그때 indexStatus가 FAILED가 된다.
     */
    private void requirePdf(String contentType, byte[] content) {
        if (contentType == null || !contentType.toLowerCase(Locale.ROOT).startsWith("application/pdf")) {
            throw new ApiException(ErrorCode.UNSUPPORTED_MEDIA_TYPE);
        }
        if (content.length < PDF_SIGNATURE.length) {
            throw new ApiException(ErrorCode.UNSUPPORTED_MEDIA_TYPE);
        }
        for (int i = 0; i < PDF_SIGNATURE.length; i++) {
            if (content[i] != PDF_SIGNATURE[i]) {
                throw new ApiException(ErrorCode.UNSUPPORTED_MEDIA_TYPE);
            }
        }
    }

    private String requireTitle(String title) {
        if (title == null || title.isBlank()) {
            throw invalid("title", "REQUIRED", "제목을 입력해 주세요.");
        }
        String trimmed = title.trim();
        if (trimmed.length() > MAX_TITLE_LENGTH) {
            throw invalid("title", "TOO_LONG", "제목이 너무 깁니다.");
        }
        return trimmed;
    }

    /** 남의 사업 문서 종류를 붙이지 못하게 막는다. 내려둔 종류도 막는다. */
    private Long requireTypeOfBusiness(String typeId, Long businessId) {
        Long id = bodyId(typeId, "typeId");
        DocumentType type = documentTypeRepository.findById(id)
                .orElseThrow(() -> invalid("typeId", "NOT_FOUND", "문서 종류를 찾을 수 없습니다."));
        if (!type.getBusinessId().equals(businessId)) {
            throw invalid("typeId", "BUSINESS_MISMATCH", "이 사업의 문서 종류가 아닙니다.");
        }
        if (!type.isActive()) {
            throw invalid("typeId", "INACTIVE", "사용하지 않는 문서 종류입니다.");
        }
        return id;
    }

    private LocalDate requireDate(String value) {
        if (value == null || value.isBlank()) {
            throw invalid("effectiveDate", "REQUIRED", "시행일을 입력해 주세요.");
        }
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw invalid("effectiveDate", "INVALID", "날짜 형식을 확인해 주세요.");
        }
    }

    private SourceType requireSourceType(String value) {
        if (value == null || value.isBlank()) {
            throw invalid("sourceType", "REQUIRED", "출처를 선택해 주세요.");
        }
        try {
            return SourceType.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw invalid("sourceType", "INVALID", "FILE 또는 LINK여야 합니다.");
        }
    }

    // =====================================================
    // 거들기
    // =====================================================

    /**
     * 올린 파일의 원본 이름.
     *
     * 경로가 섞여 들어올 수 있어 마지막 조각만 쓴다. 저장 경로에는 쓰지 않고
     * 내려받을 때 보여 주기만 하지만, 그대로 두면 화면에 전체 경로가 노출된다.
     */
    private String fileName(MultipartFile file) {
        String original = file.getOriginalFilename();
        if (original == null || original.isBlank()) {
            return "document.pdf";
        }
        String normalized = original.replace('\\', '/');
        String bare = normalized.substring(normalized.lastIndexOf('/') + 1).trim();
        if (bare.isEmpty()) {
            return "document.pdf";
        }
        return bare.length() > MAX_FILE_NAME_LENGTH
                ? bare.substring(bare.length() - MAX_FILE_NAME_LENGTH)
                : bare;
    }

    private byte[] read(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("올린 파일을 읽지 못했다", e);
        }
    }

    /**
     * 새 파일의 세대 번호. 현재 번호, 대기 번호, 색인 행의 최대 번호보다 커야 한다.
     * 어느 것과 겹쳐도 NLP가 색인 행을 만들 때 유일 제약에 걸린다.
     */
    private int nextFileVersion(Document document) {
        int highest = Math.max(document.getFileVersion(),
                document.getPendingFileVersion() == null ? 0 : document.getPendingFileVersion());
        highest = Math.max(highest,
                documentReferenceRepository.maxIndexedFileVersion(document.getId()));
        return highest + 1;
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** multipart의 version은 문자열로 온다. 본문 값이라 틀리면 422다. */
    private int requireVersionValue(String value) {
        if (value == null || value.isBlank()) {
            throw invalid("version", "REQUIRED", "version을 보내 주세요.");
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            throw invalid("version", "INVALID", "version 형식을 확인해 주세요.");
        }
    }

    private void requireVersion(int current, int requested) {
        if (current != requested) {
            throw new ApiException(ErrorCode.VERSION_CONFLICT);
        }
    }

    private void audit(String action, Long businessId, Long targetId, Long actorId) {
        auditLogRepository.save(
                AuditLog.of(businessId, action, "DOCUMENT", String.valueOf(targetId), actorId));
    }

    /**
     * 삭제 계열은 사유를 함께 남긴다(명세 DOC07·DOC08).
     *
     * 문서 번호와 사유만 넣는다. 제목이나 파일명을 넣으면 지우려던 내용이 감사 표에
     * 그대로 남아 삭제가 완결되지 않는다.
     */
    private void audit(String action, Long businessId, Long targetId, Long actorId,
                       DeleteReason reason) {
        auditLogRepository.save(AuditLog.of(businessId, action, "DOCUMENT", String.valueOf(targetId),
                actorId, Map.of("reason", reason.name())));
    }

    /** 경로 변수는 400이다(명세 1.3). 본문 값과 다르다. */
    private Long pathId(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException | NullPointerException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }

    private ApiException invalid(String field, String code, String message) {
        return new ApiException(ErrorCode.VALIDATION_ERROR,
                List.of(new ApiException.FieldError(field, code, message)));
    }

    /** 본문 값은 422다(명세 1.3). */
    private Long bodyId(String value, String field) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException | NullPointerException e) {
            throw invalid(field, "INVALID", "형식을 확인해 주세요.");
        }
    }
}
