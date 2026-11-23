package com.axportal.document;

import java.util.List;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import com.axportal.document.domain.Document;

/**
 * 문서에 딸린 다른 테이블을 다룬다. 참조 확인과 색인 정리다.
 *
 * 네이티브 쿼리를 쓴다. tasks·qa_items·intents는 다른 기능이 소유한 테이블이고
 * 엔티티가 이 브랜치에 있는지에 기대지 않으려는 것이다. 컬럼 이름은 V1에 고정돼 있다.
 *
 * 이름은 최대 20건만 가져온다. 참조가 많을 때 오류 메시지가 끝없이 길어지는 것을 막는다
 * (명세 DOC07 "이름을 최대 20건까지 함께 제공").
 */
public interface DocumentReferenceRepository extends Repository<Document, Long> {

    @Query(value = "SELECT count(*) FROM task_templates WHERE document_id = :id",
            nativeQuery = true)
    long countTemplates(@Param("id") Long documentId);

    @Query(value = "SELECT name FROM task_templates WHERE document_id = :id "
            + "ORDER BY id LIMIT 20", nativeQuery = true)
    List<String> templateNames(@Param("id") Long documentId);

    /** 할 일은 템플릿에서 복사된 값이라 관리자가 정리할 수 없다. 건수만 준다(명세 DOC07). */
    @Query(value = "SELECT count(*) FROM tasks WHERE document_id = :id", nativeQuery = true)
    long countTasks(@Param("id") Long documentId);

    @Query(value = "SELECT count(*) FROM qa_items WHERE document_id = :id", nativeQuery = true)
    long countQaItems(@Param("id") Long documentId);

    @Query(value = "SELECT question FROM qa_items WHERE document_id = :id "
            + "ORDER BY id LIMIT 20", nativeQuery = true)
    List<String> qaQuestions(@Param("id") Long documentId);

    @Query(value = "SELECT count(*) FROM intents WHERE target_document_id = :id",
            nativeQuery = true)
    long countIntents(@Param("id") Long documentId);

    @Query(value = "SELECT name FROM intents WHERE target_document_id = :id "
            + "ORDER BY id LIMIT 20", nativeQuery = true)
    List<String> intentNames(@Param("id") Long documentId);

    /**
     * 추출한 구절을 지운다.
     *
     * document_index_versions를 지우면 외래키가 CASCADE라 구절도 따라 지워지지만,
     * 순서를 코드에 드러내 두는 편이 낫다. 지우는 범위가 한눈에 보인다.
     */
    /**
     * 그 색인 판이 이 문서의 것인지 본다.
     *
     * documents의 복합 외래키 (current_index_version_id, id)가 같은 것을 막는데,
     * 위반은 커밋 때 터져 트랜잭션이 통째로 되돌아간다. 그러면 상태가 RUNNING으로
     * 남아 다음 회차가 같은 요청을 되풀이한다. 반영 전에 미리 본다.
     *
     * 파일 세대 번호도 함께 본다. 같은 문서의 이전 판 색인 번호가 와도 외래키는 통과하므로,
     * 번호까지 맞아야 이번에 보낸 파일의 색인으로 받아들인다.
     */
    @Query(value = "SELECT count(*) FROM document_index_versions "
            + "WHERE id = :versionId AND document_id = :documentId "
            + "AND file_version = :fileVersion", nativeQuery = true)
    long countIndexVersion(@Param("versionId") Long versionId,
                           @Param("documentId") Long documentId,
                           @Param("fileVersion") int fileVersion);

    /**
     * 그 문서의 색인 행 가운데 가장 큰 파일 세대 번호. 없으면 0이다.
     *
     * 색인 행은 (document_id, file_version)이 유일하다. 교체하며 새 번호를 정할 때
     * 한 번 쓴 번호를 다시 쓰지 않으려고 본다. 실패한 새 파일이 남긴 행도 센다.
     */
    @Query(value = "SELECT COALESCE(max(file_version), 0) FROM document_index_versions "
            + "WHERE document_id = :id", nativeQuery = true)
    int maxIndexedFileVersion(@Param("id") Long documentId);

    @Modifying
    @Query(value = "DELETE FROM document_chunks WHERE document_id = :id", nativeQuery = true)
    void deleteChunks(@Param("id") Long documentId);

    /**
     * 현재 색인을 뺀 나머지 구절을 지운다. 교체가 전환된 뒤의 이전 판과 실패한 시도의
     * 흔적이 대상이다. 현재 색인이 없으면 keepVersionId에 -1을 넘긴다.
     */
    @Modifying
    @Query(value = "DELETE FROM document_chunks WHERE document_id = :id "
            + "AND index_version_id <> :keepVersionId", nativeQuery = true)
    void deleteChunksExcept(@Param("id") Long documentId,
                            @Param("keepVersionId") Long keepVersionId);

    @Modifying
    @Query(value = "DELETE FROM document_index_versions WHERE document_id = :id "
            + "AND id <> :keepVersionId", nativeQuery = true)
    void deleteIndexVersionsExcept(@Param("id") Long documentId,
                                   @Param("keepVersionId") Long keepVersionId);

    @Modifying
    @Query(value = "DELETE FROM document_index_versions WHERE document_id = :id",
            nativeQuery = true)
    void deleteIndexVersions(@Param("id") Long documentId);
}