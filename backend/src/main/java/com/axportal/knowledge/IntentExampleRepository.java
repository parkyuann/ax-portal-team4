package com.axportal.knowledge;

import com.axportal.knowledge.domain.IntentExample;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Collection;
import java.util.List;

public interface IntentExampleRepository extends JpaRepository<IntentExample, Long> {

    /**
     * NLP04 목록. 비활성 예시도 포함한다. 되살리려면 보여야 한다.
     * 정렬은 id로 고정한다. 명세 1.1의 허용 sort 목록에 예시가 없다.
     */
    Page<IntentExample> findByIntentIdOrderByIdAsc(Long intentId, Pageable pageable);

    /** 등록 전 중복 확인. 유일 제약(intent_id, question)과 같은 범위다. */
    boolean existsByIntentIdAndQuestion(Long intentId, String question);

    /** 수정 전 중복 확인. 자기 자신은 제외한다. */
    boolean existsByIntentIdAndQuestionAndIdNot(Long intentId, String question, Long id);

    /** 내보내기용. 비활성 예시도 포함한다. */
    List<IntentExample> findByIntentIdInOrderByIdAsc(Collection<Long> intentIds);
}
