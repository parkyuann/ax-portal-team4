package com.axportal.task.domain;

import jakarta.persistence.*;
import java.io.Serializable;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 할 일의 담당자. 복합 기본키 (task_id, user_id).
 *
 * 과정의 course_assignees를 할 일의 area_id로 찾아 채운다. 과정 담당이 바뀌면
 * 이 표도 다시 맞춰야 하는데, 어디까지 반영할지는 명세 17절에서 미확정이다.
 */
@Entity
@Table(name = "task_assignees")
@IdClass(TaskAssignee.Pk.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TaskAssignee {

    @Id
    @Column(name = "task_id")
    private Long taskId;

    @Id
    @Column(name = "user_id")
    private Long userId;

    public static TaskAssignee of(Long taskId, Long userId) {
        TaskAssignee assignee = new TaskAssignee();
        assignee.taskId = taskId;
        assignee.userId = userId;
        return assignee;
    }

    @EqualsAndHashCode
    @NoArgsConstructor
    public static class Pk implements Serializable {
        private Long taskId;
        private Long userId;
    }
}