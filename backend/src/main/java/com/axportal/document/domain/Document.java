package com.axportal.document.domain;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 업무 문서. 올린 PDF이거나 외부 주소다(명세 10절).
 *
 * 삭제 대신 active=false로 내린다. 템플릿과 할 일, Q&A, 의도가 document_id로 이 행을
 * 참조해서 지우면 연결이 끊긴다. 참조가 없는 문서만 DOC07로 실제로 지울 수 있다.
 *
 * 지금은 조회(DOC01·DOC02)에 쓰는 컬럼만 매핑한다. 색인 추적 컬럼(index_job_id,
 * index_message, indexed_at, file_hash)은 색인 연동 단계에서 더한다.
 */
@Entity
@Table(name = "documents")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Document {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "business_id", nullable = false)
    private Long businessId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(name = "document_type_id", nullable = false)
    private Long typeId;

    @Column(name = "effective_date", nullable = false)
    private LocalDate effectiveDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 10)
    private SourceType sourceType;

    @Column(length = 2000)
    private String url;

    /** 응답에 싣지 않는다. 파일 경로를 그대로 내보내지 않는다(명세 DOC02). */
    @Column(name = "storage_path", length = 500)
    private String storagePath;

    @Column(name = "file_name", length = 255)
    private String fileName;

    @Column(name = "file_size")
    private Long fileSize;

    /** 업로드 시점에는 비어 있고 색인이 끝나면 그 색인 행에서 복사한다. */
    @Column(name = "page_count")
    private Integer pageCount;

    @Enumerated(EnumType.STRING)
    @Column(name = "index_status", nullable = false, length = 20)
    private IndexStatus indexStatus;

    /** 파일이 몇 번째 세대인지다. 아래 version과 다른 값이다. */
    @Column(name = "file_version", nullable = false)
    private int fileVersion;

    @Column(name = "file_replaced_at")
    private OffsetDateTime fileReplacedAt;

    @Column(name = "file_removed_at")
    private OffsetDateTime fileRemovedAt;

    /**
     * 지금 검색이 쓰는 색인.
     *
     * DB에서는 (current_index_version_id, id)가 document_index_versions(id, document_id)를
     * 가리키는 복합 FK다. 두 번째 컬럼이 이 엔티티의 기본키라 연관으로 매핑하면 Hibernate가
     * id를 외래키 컬럼으로도 쓰려 한다. 그래서 값만 들고 전환은 UPDATE 한 번으로 한다.
     */
    @Column(name = "current_index_version_id")
    private Long currentIndexVersionId;

    @Column(nullable = false)
    private boolean active;

    @Version
    @Column(nullable = false)
    private int version = 1;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "file_hash", length = 64)
    private String fileHash;

    /** NLP가 돌려준 색인 작업 번호. 이 번호로 상태를 물어본다. */
    @Column(name = "index_job_id", length = 64)
    private String indexJobId;

    @Column(name = "index_message", length = 500)
    private String indexMessage;

    @Column(name = "indexed_at")
    private OffsetDateTime indexedAt;

    /**
     * 교체 중인 새 파일(명세 DOC06). 다섯 값이 함께 있거나 함께 없다.
     *
     * 새 색인이 READY가 되기 전까지 검색과 열람(DOC03)은 위의 현재 파일을 쓴다. 두 판이
     * 섞이지 않게 하려고 새 파일은 따로 두었다가 전환 시점에 한 번에 바꾼다.
     * pendingFileVersion은 색인 행의 (document_id, file_version) 유일 제약 때문에 한 번
     * 쓴 번호를 다시 쓰지 않는다.
     */
    @Column(name = "pending_storage_path", length = 500)
    private String pendingStoragePath;

    @Column(name = "pending_file_name", length = 255)
    private String pendingFileName;

    @Column(name = "pending_file_size")
    private Long pendingFileSize;

    @Column(name = "pending_file_hash", length = 64)
    private String pendingFileHash;

    @Column(name = "pending_file_version")
    private Integer pendingFileVersion;

    /** 실패한 뒤 다시 요청한 횟수. 새 파일이 들어오면 0으로 돌아간다. */
    @Column(name = "index_attempts", nullable = false)
    private int indexAttempts;

    /** 이 시각이 되기 전에는 색인을 다시 요청하지 않는다. */
    @Column(name = "index_next_attempt_at")
    private OffsetDateTime indexNextAttemptAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    /**
     * 올린 PDF 문서.
     *
     * 색인 상태를 QUEUED로 두기만 하고 NLP를 여기서 부르지 않는다. 명세 DOC04가
     * "색인은 QUEUED 후 비동기"라 요청은 뒤에서 집어 간다. 등록이 NLP에 매이면
     * 색인 서비스가 잠깐 멈출 때 문서를 올릴 수 없다.
     */
    public static Document file(Long businessId, String title, Long typeId,
                                LocalDate effectiveDate, String storagePath, String fileName,
                                long fileSize, String fileHash, Long createdBy) {
        Document document = base(businessId, title, typeId, effectiveDate, createdBy);
        document.sourceType = SourceType.FILE;
        document.storagePath = storagePath;
        document.fileName = fileName;
        document.fileSize = fileSize;
        document.fileHash = fileHash;
        document.indexStatus = IndexStatus.QUEUED;
        return document;
    }

    /**
     * 외부 주소 문서.
     *
     * 색인 상태는 반드시 NONE이다. 컬럼 기본값이 QUEUED라 그대로 두면 V3의
     * ck_documents_link_not_indexed에 걸려 저장이 깨진다. 링크는 서버가 내려받지
     * 않으므로 색인할 내용이 없다.
     */
    public static Document link(Long businessId, String title, Long typeId,
                                LocalDate effectiveDate, String url, Long createdBy) {
        Document document = base(businessId, title, typeId, effectiveDate, createdBy);
        document.sourceType = SourceType.LINK;
        document.url = url;
        document.indexStatus = IndexStatus.NONE;
        return document;
    }

    private static Document base(Long businessId, String title, Long typeId,
                                 LocalDate effectiveDate, Long createdBy) {
        Document document = new Document();
        document.businessId = businessId;
        document.title = title;
        document.typeId = typeId;
        document.effectiveDate = effectiveDate;
        document.fileVersion = 1;
        document.active = true;
        document.createdBy = createdBy;
        OffsetDateTime now = OffsetDateTime.now();
        document.createdAt = now;
        document.updatedAt = now;
        return document;
    }

    /** 파일이 있는 FILE 문서인지. LINK이거나 DOC08로 내용을 지운 문서는 아니다. */
    public boolean hasFile() {
        return sourceType == SourceType.FILE && storagePath != null;
    }

    /**
     * DOC05 메타데이터 수정.
     *
     * 사업과 출처는 바꾸지 않는다. 명세 DOC05의 요청에 없고, 파일 문서를 링크로
     * 바꾸면 올려 둔 파일이 가리키는 데 없이 남는다. 파일 교체는 DOC06이 따로 한다.
     */
    public void changeTitle(String title) {
        this.title = title;
        touch();
    }

    public void changeType(Long typeId) {
        this.typeId = typeId;
        touch();
    }

    public void changeEffectiveDate(LocalDate effectiveDate) {
        this.effectiveDate = effectiveDate;
        touch();
    }

    /** 내리면 목록·상세·파일 열람에서 빠진다. 관리자에게만 남는다. */
    public void changeActive(boolean active) {
        this.active = active;
        touch();
    }

    /** 색인 요청을 보냈다. 돌려받은 작업 번호로 상태를 묻는다. */
    public void markIndexRequested(String jobId) {
        this.indexStatus = IndexStatus.QUEUED;
        this.indexJobId = jobId;
        this.indexMessage = null;
        this.indexNextAttemptAt = null;
        touch();
    }

    /**
     * 처리 중으로 바꾼다. 이미 처리 중이면 아무것도 바꾸지 않는다.
     *
     * 상태를 묻는 주기마다 불리는데, 그때마다 updatedAt을 갱신하면 @Version이 올라가
     * 화면이 들고 있던 version이 금방 낡는다. 처리 중인 문서를 고치거나 다시 교체하려는
     * 요청이 409로 반복된다.
     */
    public void markIndexProcessing() {
        if (this.indexStatus == IndexStatus.PROCESSING) {
            return;
        }
        this.indexStatus = IndexStatus.PROCESSING;
        touch();
    }

    /**
     * 색인이 끝났다. 검색이 이 색인을 쓰도록 바꾼다.
     *
     * indexVersionId는 NLP가 돌려준 값이다. 나중에 다시 조회하면 그사이 색인이
     * 갱신됐을 때 다른 판을 가리키므로 전환 시점의 값을 쓴다.
     *
     * 쪽수도 여기서 채운다. 올릴 때는 세지 않는다. 세려면 PDF 라이브러리가 필요한데
     * 색인이 어차피 쪽을 나누므로 그 결과를 받는 편이 낫다.
     */
    public void markIndexReady(Long indexVersionId, Integer pageCount) {
        this.indexStatus = IndexStatus.READY;
        this.currentIndexVersionId = indexVersionId;
        if (pageCount != null) {
            this.pageCount = pageCount;
        }
        this.indexedAt = OffsetDateTime.now();
        this.indexMessage = null;
        this.indexAttempts = 0;
        this.indexNextAttemptAt = null;
        touch();
    }

    /** 글자가 없는 PDF다. 스캔본이라 검색에서 빠진다(명세 15절). */
    public void markIndexNoText(String message) {
        this.indexStatus = IndexStatus.NO_TEXT;
        this.indexMessage = trim(message);
        this.indexedAt = OffsetDateTime.now();
        touch();
    }

    public void markIndexFailed(String message) {
        this.indexStatus = IndexStatus.FAILED;
        this.indexMessage = trim(message);
        touch();
    }

    /**
     * 색인 흔적을 전부 지운다.
     *
     * current_index_version_id를 비우는 것이 핵심이다. 이 외래키에는 CASCADE가 없어
     * 가리키는 채로 색인 판을 지우면 제약에 걸린다. 비우고 flush한 뒤에 지워야 한다.
     */
    public void clearIndex() {
        this.currentIndexVersionId = null;
        this.indexStatus = IndexStatus.NONE;
        this.indexJobId = null;
        this.indexMessage = null;
        this.indexedAt = null;
        this.pageCount = null;
        this.indexAttempts = 0;
        this.indexNextAttemptAt = null;
        touch();
    }

    /**
     * 저장된 파일을 떼어낸다(명세 DOC08). 문서 행은 남는다.
     *
     * 경로·이름·크기·해시를 한 번에 비운다. ck_documents_source_pair가 FILE 문서에
     * storage_path나 file_removed_at 중 하나를 요구해서, 나눠서 쓰면 중간 상태가
     * 제약에 걸린다.
     */
    public void removeFile() {
        this.storagePath = null;
        this.fileName = null;
        this.fileSize = null;
        this.fileHash = null;
        this.fileRemovedAt = OffsetDateTime.now();
        // 교체 중이던 새 파일도 함께 비운다(명세 DOC08). 호출한 쪽이 먼저 경로를 읽어 지운다
        clearPending();
        clearIndex();
    }

    // =====================================================
    // DOC06 파일 교체
    // =====================================================

    /** 교체 중인 새 파일이 있는지. */
    public boolean hasPending() {
        return pendingStoragePath != null;
    }

    /**
     * 색인을 요청할 파일. 교체 중이면 새 파일이고 아니면 현재 파일이다.
     *
     * 색인 요청은 아직 쓰이지 않는 새 파일을 대상으로 해야 한다. 현재 파일을 다시
     * 보내면 교체가 영원히 전환되지 않는다.
     */
    public String indexTargetPath() {
        return pendingStoragePath != null ? pendingStoragePath : storagePath;
    }

    public String indexTargetHash() {
        return pendingStoragePath != null ? pendingFileHash : fileHash;
    }

    public Long indexTargetSize() {
        return pendingStoragePath != null ? pendingFileSize : fileSize;
    }

    public int indexTargetVersion() {
        return pendingStoragePath != null ? pendingFileVersion : fileVersion;
    }

    /**
     * 새 파일을 교체 대기로 둔다. 현재 파일과 현재 색인은 그대로다.
     *
     * 이미 대기 중인 파일이 있으면 덮어쓴다. 이전 대기 파일은 호출한 쪽이 지운다.
     * 색인 상태는 QUEUED로 돌아가고 재시도 횟수도 처음부터 센다. 실패해서 멈춘 문서를
     * 다른 파일로 다시 시도하는 길이 여기다(명세 DOC06).
     */
    public void stageReplacement(String path, String fileName, long size, String hash,
                                 int newFileVersion) {
        this.pendingStoragePath = path;
        this.pendingFileName = fileName;
        this.pendingFileSize = size;
        this.pendingFileHash = hash;
        this.pendingFileVersion = newFileVersion;
        queueIndex();
    }

    /**
     * DOC08로 파일을 지운 문서에 새 파일을 올린다. 이전 판이 없어 바로 현재 파일이 된다.
     *
     * 지운 표시(file_removed_at)를 풀고 색인은 처음부터 다시 시작한다.
     */
    public void restoreFile(String path, String fileName, long size, String hash,
                            int newFileVersion) {
        this.storagePath = path;
        this.fileName = fileName;
        this.fileSize = size;
        this.fileHash = hash;
        this.fileVersion = newFileVersion;
        this.fileRemovedAt = null;
        this.fileReplacedAt = OffsetDateTime.now();
        this.currentIndexVersionId = null;
        this.pageCount = null;
        this.indexedAt = null;
        clearPending();
        queueIndex();
    }

    /**
     * 새 색인이 READY가 되어 새 파일을 현재 파일로 올린다. 이전 파일의 경로를 돌려준다.
     *
     * 파일과 색인 포인터를 한 번에 바꿔 두 판이 섞여 보이는 구간을 없앤다. 쪽수를 모르면
     * 비운다. 이전 판의 쪽수를 남겨 두면 새 파일과 어긋난 값이 Q&A 쪽 검증에 쓰인다.
     */
    public String promotePending(Long indexVersionId, Integer newPageCount) {
        String previous = adoptPendingFile();
        markIndexReady(indexVersionId, newPageCount);
        return previous;
    }

    /**
     * 글자가 없는 새 파일(스캔본)을 현재 파일로 올린다. 이전 파일의 경로를 돌려준다.
     *
     * 처음 등록(DOC04)한 스캔본이 열람되는 것과 같게, 검색에서만 빠지고 파일은 바뀐다.
     * 이전 판의 색인은 새 파일과 맞지 않으므로 포인터를 비운다. 이 외래키에는 CASCADE가
     * 없어서 호출한 쪽이 이 변경을 flush한 뒤에 이전 색인 행을 지워야 한다.
     */
    public String promotePendingNoText(String message) {
        String previous = adoptPendingFile();
        this.currentIndexVersionId = null;
        markIndexNoText(message);
        this.indexJobId = null;
        this.indexAttempts = 0;
        this.indexNextAttemptAt = null;
        return previous;
    }

    /** 대기 파일의 값을 현재 파일로 옮기고 대기를 비운다. 이전 파일의 경로를 돌려준다. */
    private String adoptPendingFile() {
        String previous = this.storagePath;
        this.storagePath = pendingStoragePath;
        this.fileName = pendingFileName;
        this.fileSize = pendingFileSize;
        this.fileHash = pendingFileHash;
        this.fileVersion = pendingFileVersion;
        this.fileReplacedAt = OffsetDateTime.now();
        this.pageCount = null;
        clearPending();
        return previous;
    }

    /** 교체 중인 새 파일을 비운다. 값은 호출한 쪽이 먼저 읽어 두어야 한다. */
    public void clearPending() {
        this.pendingStoragePath = null;
        this.pendingFileName = null;
        this.pendingFileSize = null;
        this.pendingFileHash = null;
        this.pendingFileVersion = null;
    }

    /**
     * 실패했지만 다시 시도한다. 상태는 QUEUED로 두어 화면에는 아직 진행 중으로 보인다.
     *
     * 마지막 시도가 끝난 뒤에야 FAILED로 멈춘다. 중간에 FAILED를 보이면 관리자가 곧
     * 풀릴 일을 보고 파일을 다시 올리게 된다.
     */
    public void scheduleRetry(OffsetDateTime when, String message) {
        this.indexStatus = IndexStatus.QUEUED;
        this.indexJobId = null;
        this.indexMessage = trim(message);
        this.indexAttempts += 1;
        this.indexNextAttemptAt = when;
        touch();
    }

    /** 새 파일이 들어와 색인을 처음부터 다시 시작한다. */
    private void queueIndex() {
        this.indexStatus = IndexStatus.QUEUED;
        this.indexJobId = null;
        this.indexMessage = null;
        this.indexAttempts = 0;
        this.indexNextAttemptAt = null;
        touch();
    }

    /** index_message는 500자다. NLP가 긴 사유를 보내도 저장이 깨지지 않게 자른다. */
    private static String trim(String message) {
        if (message == null) {
            return null;
        }
        return message.length() > 500 ? message.substring(0, 500) : message;
    }

    private void touch() {
        this.updatedAt = OffsetDateTime.now();
    }
}