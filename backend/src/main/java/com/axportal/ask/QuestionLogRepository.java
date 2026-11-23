package com.axportal.ask;

import com.axportal.ask.domain.QuestionLog;
import jakarta.persistence.LockModeType;
import java.util.Optional;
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
}