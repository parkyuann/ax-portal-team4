package com.axportal.ask;

import com.axportal.document.DocumentEditions;
import com.axportal.document.domain.Document;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * 물어보기 문서 검색이 훑을 수 있는 문서.
 *
 * 문서에는 조직도 영역도 없고 사업 하나로만 갈린다. 사업에 닿는지는 호출 전에
 * BusinessAccessGuard가 확인하므로 여기서는 사업 안에서 검색 가능한 문서만 고른다.
 * 활성이고, 파일 문서이며, 검색이 쓰는 색인이 있어야 한다. 글자가 없는 문서(NO_TEXT)와
 * 내용을 지운 문서(DOC08)는 현재 색인이 없어 빠진다.
 *
 * DocumentRepository에 두지 않은 것은 문서 쪽 변경과 겹치지 않게 하려는 것이다.
 */
public interface SearchableDocumentRepository extends Repository<Document, Long> {

    @Query(value = """
            SELECT d.id FROM documents d
            WHERE d.business_id = :businessId
              AND d.active = true AND d.source_type = 'FILE'
              AND d.file_removed_at IS NULL AND d.current_index_version_id IS NOT NULL
              AND
            """ + DocumentEditions.CURRENT + """
            ORDER BY d.id ASC
            """, nativeQuery = true)
    List<Long> findSearchableIds(@Param("businessId") Long businessId);

    @Query(value = """
            SELECT c.excerpt
            FROM document_chunks c
            JOIN documents d ON d.id = c.document_id
            JOIN document_index_versions v ON v.id = c.index_version_id
            WHERE c.document_id = :documentId AND c.index_version_id = :indexVersionId
              AND c.page_no = :page AND c.chunk_no = :chunkNo
              AND d.business_id = :businessId AND d.active = true
              AND d.source_type = 'FILE' AND d.file_removed_at IS NULL
              AND d.current_index_version_id = v.id
              AND v.file_version = d.file_version AND v.completed_at IS NOT NULL
              AND
            """ + DocumentEditions.CURRENT, nativeQuery = true)
    Optional<String> findCurrentExcerpt(@Param("businessId") Long businessId,
                                        @Param("documentId") long documentId,
                                        @Param("indexVersionId") long indexVersionId,
                                        @Param("page") int page,
                                        @Param("chunkNo") int chunkNo);
}
