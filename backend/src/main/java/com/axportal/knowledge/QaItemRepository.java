package com.axportal.knowledge;

import com.axportal.knowledge.domain.QaItem;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface QaItemRepository extends JpaRepository<QaItem, Long> {

    /**
     * NLP07 목록. q는 질문과 키를 함께 본다.
     *
     * q는 서비스가 만든 소문자 LIKE 패턴을 그대로 받는다. 쿼리에서 concat으로 붙이면
     * 값이 null일 때 Postgres가 파라미터를 bytea로 읽고 lower()를 거부한다.
     *
     * 정렬은 id로 고정한다. 명세 1.1의 허용 sort 목록에 Q&A가 없다.
     */
    @Query("""
            SELECT q FROM QaItem q
             WHERE q.businessId = :businessId
               AND (:q IS NULL
                    OR lower(q.question) LIKE :q
                    OR lower(q.qaKey) LIKE :q)
             ORDER BY q.id ASC
            """)
    Page<QaItem> search(@Param("businessId") Long businessId,
                        @Param("q") String q,
                        Pageable pageable);

    /** 등록 전 키 중복 확인. 유일 제약과 같은 범위다. */
    boolean existsByBusinessIdAndQaKey(Long businessId, String qaKey);

    /** 의도의 대상 Q&A를 키로 찾는다. 키는 저장할 때 대문자로 맞춘 값이다. */
    Optional<QaItem> findByBusinessIdAndQaKey(Long businessId, String qaKey);

    /** 내보내기용. 비활성 Q&A도 포함한다. */
    List<QaItem> findByBusinessIdOrderByIdAsc(Long businessId);
}
