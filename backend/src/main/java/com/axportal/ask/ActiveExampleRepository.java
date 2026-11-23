package com.axportal.ask;

import com.axportal.knowledge.domain.IntentExample;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * 검색에 쓸 활성 예시.
 *
 * 활성 의도에 속한 활성 예시만 고른다. 비활성 의도의 예시가 남아 있으면 내려간 의도가
 * 후보로 올라오기 때문이다. 사업 안의 것만 보내 다른 사업 자료가 섞이지 않게 한다.
 *
 * 순서를 id로 고정한다. NLP가 목록의 해시로 예시 임베딩 캐시를 구분하므로, 같은
 * 내용이 같은 순서로 가야 같은 해시가 나와 캐시를 다시 쓴다.
 */
public interface ActiveExampleRepository extends Repository<IntentExample, Long> {

    @Query("""
            SELECT new com.axportal.ask.ExampleRef(e.id, e.intentId, e.question)
            FROM IntentExample e, Intent i
            WHERE e.intentId = i.id
              AND i.businessId = :businessId
              AND i.active = true
              AND e.active = true
            ORDER BY e.id ASC
            """)
    List<ExampleRef> findActive(@Param("businessId") Long businessId);
}
