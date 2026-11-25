package com.axportal.ask;

import com.axportal.ask.domain.QuestionLog;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface QuestionLogRepository extends JpaRepository<QuestionLog, Long> {

    /**
     * 행에 쓰기 잠금을 걸고 읽는다. 같은 질문에 대한 선택(ASK02)과 답 없음(ASK03)의
     * 동시 요청을 줄 세우려는 것이다. 호출하는 쪽에 트랜잭션이 있어야 한다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from QuestionLog l where l.id = :id")
    Optional<QuestionLog> findByIdForUpdate(@Param("id") Long id);

    /**
     * NLP10 목록. noAnswer와 status는 주지 않으면 거르지 않는다.
     * 최신순이고, 같은 시각이면 id가 큰 쪽이 먼저다. (business_id, created_at) 색인을 탄다.
     */
    @Query("""
            SELECT l FROM QuestionLog l
             WHERE l.businessId = :businessId
               AND (:noAnswer IS NULL OR l.noAnswer = :noAnswer)
               AND (:unansweredOnly = false OR l.noAnswer = true OR l.resultType = :unansweredType)
               AND (:status IS NULL OR l.status = :status)
             ORDER BY l.createdAt DESC, l.id DESC
            """)
    Page<QuestionLog> search(@Param("businessId") Long businessId,
                             @Param("noAnswer") Boolean noAnswer,
                             @Param("unansweredOnly") boolean unansweredOnly,
                             @Param("unansweredType") String unansweredType,
                             @Param("status") String status,
                             Pageable pageable);
}
