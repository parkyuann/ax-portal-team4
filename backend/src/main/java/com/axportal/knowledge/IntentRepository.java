package com.axportal.knowledge;

import com.axportal.knowledge.domain.Intent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface IntentRepository extends JpaRepository<Intent, Long> {

    /**
     * NLP01 목록. q는 이름과 키를 함께 본다.
     *
     * q는 서비스가 만든 소문자 LIKE 패턴을 그대로 받는다. 쿼리에서 concat으로 붙이지
     * 않는 이유는 Q&A 목록과 같다.
     */
    @Query("""
            SELECT i FROM Intent i
             WHERE i.businessId = :businessId
               AND (:q IS NULL
                    OR lower(i.name) LIKE :q
                    OR lower(i.intentKey) LIKE :q)
             ORDER BY i.id ASC
            """)
    Page<Intent> search(@Param("businessId") Long businessId,
                        @Param("q") String q,
                        Pageable pageable);

    /** 등록 전 키 중복 확인. 유일 제약과 같은 범위다. */
    boolean existsByBusinessIdAndIntentKey(Long businessId, String intentKey);

    /** 내보내기용. 비활성 의도도 포함한다. */
    List<Intent> findByBusinessIdOrderByIdAsc(Long businessId);
}
