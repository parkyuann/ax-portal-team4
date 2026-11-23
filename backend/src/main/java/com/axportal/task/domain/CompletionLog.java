package com.axportal.task.domain;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 완료·취소·확인·메모 이력. 쌓기만 하고 지우거나 고치지 않는다(명세 F06).
 *
 * 마감 스냅샷(rawDate, dueDate)을 함께 남긴다. 나중에 과정 일정이 바뀌어 할 일의
 * 마감이 옮겨져도, 그때 무슨 날짜를 보고 처리했는지가 남아야 하기 때문이다.
 *
 * actedAs는 누가 눌렀는지가 아니라 누구 몫이었는지를 적는다. 대리 처리(F31)가
 * 붙기 전까지는 전부 SELF다.
 */
@Entity
@Table(name = "completion_logs")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CompletionLog {

    public enum Action {
        /** 완료 */
        COMPLETE,
        /** 완료 취소. 리더 확인도 함께 풀린다 */
        CANCEL,
        /** 리더 확인 */
        REVIEW,
        /** 확인만 취소. 완료는 그대로 둔다 */
        REVIEW_CANCEL,
        /** 마감 없는 상시 업무에 "언제 확인했다"를 남기는 기록. 완료가 아니다 */
        NOTE
    }

    public enum ActedAs {
        SELF,
        ON_BEHALF
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "task_id", nullable = false)
    private Long taskId;

    /** 과정별 피드를 뽑을 때 할 일을 거치지 않도록 함께 둔다. */
    @Column(name = "course_id", nullable = false)
    private Long courseId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Action action;

    @Enumerated(EnumType.STRING)
    @Column(name = "acted_as", nullable = false, length = 20)
    private ActedAs actedAs;

    @Column(name = "actor_id", nullable = false)
    private Long actorId;

    @Column(columnDefinition = "text")
    private String memo;

    @Column(name = "raw_date")
    private LocalDate rawDate;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    /** 처리 시점의 마감을 함께 박아 둔다. */
    public static CompletionLog of(Task task, Action action, Long actorId, String memo) {
        CompletionLog log = new CompletionLog();
        log.taskId = task.getId();
        log.courseId = task.getCourseId();
        log.action = action;
        log.actedAs = ActedAs.SELF;
        log.actorId = actorId;
        log.memo = memo;
        log.rawDate = task.getRawDate();
        log.dueDate = task.getDueDate();
        log.createdAt = OffsetDateTime.now();
        return log;
    }
}