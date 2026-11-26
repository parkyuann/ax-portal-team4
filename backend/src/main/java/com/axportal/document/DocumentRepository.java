package com.axportal.document;

import com.axportal.document.domain.Document;
import com.axportal.document.domain.SourceType;
import jakarta.persistence.LockModeType;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DocumentRepository extends JpaRepository<Document, Long> {

    List<Document> findByBusinessIdAndSourceType(Long businessId, SourceType sourceType);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT d FROM Document d WHERE d.id = :id AND d.fileHash = :hash AND d.version = :version")
    Optional<Document> lockTransferReference(@Param("id") Long id, @Param("hash") String hash,
                                             @Param("version") int version);

    /**
     * DOC01 목록.
     *
     * 비활성 문서는 목록에서 뺀다(명세 DOC01). 다만 관리자까지 막으면 내려둔 문서를
     * 찾을 수 없어 되살릴 방법이 사라지므로 includeInactive로 연다. 분류 목록(LST02)이
     * 관리자에게 비활성 사업을 열어 주는 것과 같은 규칙이다.
     *
     * q는 서비스에서 소문자 LIKE 패턴으로 만들어 넘긴다. 여기서 concat으로 붙이면
     * 값이 null일 때 파라미터 타입이 정해지지 않아 Postgres가 bytea로 읽고 거부한다.
     *
     * 정렬은 시행일 내림차순으로 고정한다. 명세 1.1의 허용 sort 목록에 문서가 없다.
     */
    @Query("""
            SELECT d FROM Document d
            WHERE d.businessId = :businessId
              AND (:includeInactive = true OR d.active = true)
              AND (:typeId IS NULL OR d.typeId = :typeId)
              AND (:q IS NULL OR lower(d.title) LIKE :q)
            ORDER BY d.effectiveDate DESC, d.id DESC
            """)
    Page<Document> search(@Param("businessId") Long businessId,
                          @Param("includeInactive") boolean includeInactive,
                          @Param("typeId") Long typeId,
                          @Param("q") String q,
                          Pageable pageable);

    /**
     * 색인을 요청해야 하는 문서.
     *
     * 등록은 QUEUED로 표시만 하고 NLP를 부르지 않는다(명세 DOC04 "색인은 QUEUED 후
     * 비동기"). 여기서 집어 간다. 작업 번호가 아직 없는 것이 요청 전이라는 표시다.
     *
     * 파일이 실제로 있어야 보낸다. DOC08로 내용을 지우면 경로와 해시가 비므로 제외된다.
     * 교체 중인 문서(DOC06)는 새 파일이 대상이라 그 값이 있는지를 본다. 내려둔 문서도
     * 색인한다. 되살릴 때 다시 색인하지 않아도 되고, 검색은 active로 따로 거른다.
     *
     * 실패 뒤 다시 요청하는 문서는 정해 둔 시각이 지난 것만 나온다(명세 DOC06 재시도).
     * now를 넘겨 받는 이유는 DB 시계와 서버 시계가 어긋나도 한쪽 기준으로만 비교하려는 것이다.
     */
    @Query("""
            SELECT d.id FROM Document d
            WHERE d.indexStatus = com.axportal.document.domain.IndexStatus.QUEUED
              AND d.indexJobId IS NULL
              AND d.sourceType = com.axportal.document.domain.SourceType.FILE
              AND COALESCE(d.pendingStoragePath, d.storagePath) IS NOT NULL
              AND COALESCE(d.pendingFileHash, d.fileHash) IS NOT NULL
              AND COALESCE(d.pendingFileSize, d.fileSize) IS NOT NULL
              AND (d.indexNextAttemptAt IS NULL OR d.indexNextAttemptAt <= :now)
            ORDER BY d.id ASC
            """)
    List<Long> findPendingRequestIds(@Param("now") OffsetDateTime now, Pageable pageable);

    /**
     * 상태를 물어봐야 하는 문서. 작업 번호가 있고 아직 끝나지 않은 것들이다.
     *
     * V3의 ix_documents_pending_index가 이 조회를 위해 만들어졌다.
     */
    @Query("""
            SELECT d.id FROM Document d
            WHERE d.indexJobId IS NOT NULL
              AND d.indexStatus IN (com.axportal.document.domain.IndexStatus.QUEUED,
                                    com.axportal.document.domain.IndexStatus.PROCESSING)
            ORDER BY d.id ASC
            """)
    List<Long> findRunningIds(Pageable pageable);
}