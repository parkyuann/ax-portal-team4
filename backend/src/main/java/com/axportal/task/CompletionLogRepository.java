package com.axportal.task;

import com.axportal.task.domain.CompletionLog;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CompletionLogRepository extends JpaRepository<CompletionLog, Long> {

    /** TSK03 상세의 이력. 오래된 것부터 보여 준다. */
    List<CompletionLog> findByTaskIdOrderByCreatedAtAscIdAsc(Long taskId);
}