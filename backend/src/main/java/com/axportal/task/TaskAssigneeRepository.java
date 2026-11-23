package com.axportal.task;

import com.axportal.task.domain.TaskAssignee;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskAssigneeRepository
        extends JpaRepository<TaskAssignee, TaskAssignee.Pk> {

    List<TaskAssignee> findByTaskIdIn(Collection<Long> taskIds);

    /** 완료 권한 검사. 그 할 일의 담당자인지 본다. */
    boolean existsByTaskIdAndUserId(Long taskId, Long userId);

    void deleteByTaskIdIn(Collection<Long> taskIds);
}