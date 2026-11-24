package com.axportal.task.domain;

import com.axportal.task.schedule.DueDateCalculator.Due;
import com.axportal.task.schedule.MonthlyCycleCalculator.Cycle;
import com.axportal.task.schedule.ShiftReason;
import com.axportal.template.domain.TaskTemplate;
import com.axportal.template.domain.TemplateBase;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 과정에 찍힌 할 일.
 *
 * title, needs_review, document_id, offset_days를 생성 시점 값으로 복사해 둔다.
 * 템플릿을 고치면 미완료 할 일에는 TemplateTaskSync가 새 값을 맞추고(운영 Q&A 23),
 * 완료된 할 일은 그대로 두므로 화면의 title이 템플릿의 현재 이름과 다를 수 있다.
 *
 * raw_date를 따로 둔다. due_date만 있으면 되돌릴 기준이 없다. 쉬는 날이 바뀌어
 * 마감을 다시 계산할 때 이 값에서 출발한다.
 *
 * template_id가 null이면 과정 하나에만 붙인 일회성 할 일이다(F29). 유일 제약
 * uq_tasks_course_template_cycle은 null끼리 같지 않다고 보므로 여러 개 들어간다.
 */
@Entity
@Table(name = "tasks")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Task {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "business_id", nullable = false)
    private Long businessId;

    @Column(name = "course_id", nullable = false)
    private Long courseId;

    /** 일회성 할 일은 null이다. */
    @Column(name = "template_id")
    private Long templateId;

    @Column(name = "area_id", nullable = false)
    private Long areaId;

    /** 템플릿 이름. 미완료 할 일은 템플릿 이름이 바뀌면 따라가고, 완료된 할 일은 그대로 둔다. */
    @Column(nullable = false, length = 200)
    private String title;

    @Column(name = "needs_review", nullable = false)
    private boolean needsReview;

    /**
     * 기준 종류. 템플릿이 시작일과 종료일 사이에서 바뀌면 따라가고, 월 주기·상시 업무와 오가는 변경은 따라가지 않는다.
     * 과정 기간이 바뀔 때 새 기준일을 시작일에서 잡을지 종료일에서 잡을지 가른다.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "base_type", nullable = false, length = 20)
    private TemplateBase baseType;

    @Column(name = "document_id")
    private Long documentId;

    /** 월 주기는 1부터, 그 밖은 0이다. */
    @Column(name = "cycle_no", nullable = false)
    private int cycleNo;

    @Column(name = "cycle_start")
    private LocalDate cycleStart;

    @Column(name = "cycle_end")
    private LocalDate cycleEnd;

    /** 마감을 센 기준일. 상시 업무는 null이다. */
    @Column(name = "base_date")
    private LocalDate baseDate;

    @Column(name = "offset_days", nullable = false)
    private int offsetDays;

    /** 당기기 전 날짜. 상시 업무는 null이다. */
    @Column(name = "raw_date")
    private LocalDate rawDate;

    /** 당긴 뒤 마감. 상시 업무는 null이다. */
    @Column(name = "due_date")
    private LocalDate dueDate;

    /**
     * 당긴 사유. Postgres text[]라 배열 타입을 지정한다.
     * enum 배열은 매핑이 까다로워 이름만 담는다. 값은 ShiftReason과 같다.
     */
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "shift_reasons", nullable = false)
    private List<String> shiftReasons = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TaskStatus status;

    @Column(name = "completed_by")
    private Long completedBy;

    @Column(name = "completed_at")
    private OffsetDateTime completedAt;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private OffsetDateTime reviewedAt;

    @Version
    @Column(nullable = false)
    private int version = 1;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    /** START·END 할 일. 주기가 없어 cycleNo는 0이다. */
    public static Task scheduled(Long businessId, Long courseId, TaskTemplate template,
                                 LocalDate baseDate, int offsetDays, Due due) {
        Task task = base(businessId, courseId, template);
        task.cycleNo = 0;
        task.baseDate = baseDate;
        task.offsetDays = offsetDays;
        task.rawDate = due.rawDate();
        task.dueDate = due.dueDate();
        task.shiftReasons = names(due.reasons());
        return task;
    }

    /** CYCLE_END 할 일. 주기 종료일을 기준일로 센다. */
    public static Task cyclic(Long businessId, Long courseId, TaskTemplate template,
                              Cycle cycle, int offsetDays, Due due) {
        Task task = scheduled(businessId, courseId, template, cycle.end(), offsetDays, due);
        task.cycleNo = cycle.cycleNo();
        task.cycleStart = cycle.start();
        task.cycleEnd = cycle.end();
        return task;
    }

    /**
     * ALWAYS 상시 업무. 마감이 없어 날짜를 비우고 offset은 0으로 둔다
     * (명세 15절 "ALWAYS는 날짜null·offset0"). 완료 처리 대신 NOTE 기록을 남긴다.
     */
    public static Task always(Long businessId, Long courseId, TaskTemplate template) {
        Task task = base(businessId, courseId, template);
        task.cycleNo = 0;
        task.offsetDays = 0;
        return task;
    }

    private static Task base(Long businessId, Long courseId, TaskTemplate template) {
        Task task = new Task();
        task.businessId = businessId;
        task.courseId = courseId;
        task.templateId = template.getId();
        task.areaId = template.getAreaId();
        task.title = template.getName();
        task.needsReview = template.isNeedsReview();
        task.baseType = template.getBaseType();
        task.documentId = template.getDocumentId();
        task.shiftReasons = new ArrayList<>();
        task.status = TaskStatus.TODO;
        OffsetDateTime now = OffsetDateTime.now();
        task.createdAt = now;
        task.updatedAt = now;
        return task;
    }

    private static List<String> names(List<ShiftReason> reasons) {
        List<String> names = new ArrayList<>(reasons.size());
        for (ShiftReason reason : reasons) {
            names.add(reason.name());
        }
        return names;
    }

    /**
     * 쉬는 날이나 과정 기간이 바뀌어 마감을 다시 잡는다.
     * 완료된 할 일은 원 마감을 지켜야 하므로 부르는 쪽이 걸러서 넘긴다.
     */
    public void reschedule(LocalDate baseDate, int offsetDays, Due due) {
        this.baseDate = baseDate;
        this.offsetDays = offsetDays;
        this.rawDate = due.rawDate();
        this.dueDate = due.dueDate();
        this.shiftReasons = names(due.reasons());
        this.updatedAt = OffsetDateTime.now();
    }

    /**
     * 템플릿의 기준 종류가 시작일과 종료일 사이에서 바뀌어 기준일부터 다시 잡는다
     * (운영 Q&A 23). 기준 종류도 새 값으로 바꾼다. 완료된 할 일은 부르는 쪽이 걸러서 넘긴다.
     */
    public void rebase(TemplateBase baseType, LocalDate baseDate, int offsetDays, Due due) {
        this.baseType = baseType;
        reschedule(baseDate, offsetDays, due);
    }

    /**
     * 템플릿이 바뀌어 미완료 할 일의 값을 맞춘다(운영 Q&A 23). 마감은 여기서 건드리지
     * 않는다. 완료된 할 일은 부르는 쪽이 걸러서 넘긴다.
     *
     * @return 바뀐 값이 있으면 true
     */
    public boolean applyTemplate(String title, Long areaId, boolean needsReview, Long documentId) {
        if (this.title.equals(title)
                && this.areaId.equals(areaId)
                && this.needsReview == needsReview
                && Objects.equals(this.documentId, documentId)) {
            return false;
        }
        this.title = title;
        this.areaId = areaId;
        this.needsReview = needsReview;
        this.documentId = documentId;
        this.updatedAt = OffsetDateTime.now();
        return true;
    }

    /** 완료. 처리자와 시각은 함께 채워진다(ck_tasks_completed_pair). */
    public void complete(Long actorId) {
        this.status = TaskStatus.DONE;
        this.completedBy = actorId;
        this.completedAt = OffsetDateTime.now();
        this.updatedAt = OffsetDateTime.now();
    }

    /**
     * 완료 취소. 리더 확인도 함께 푼다(명세 16절 "완료가 취소되면 리더 확인도 해제").
     * 확인만 남으면 ck_tasks_review_needs_complete에도 걸린다.
     */
    public void cancelComplete() {
        this.status = TaskStatus.TODO;
        this.completedBy = null;
        this.completedAt = null;
        this.reviewedBy = null;
        this.reviewedAt = null;
        this.updatedAt = OffsetDateTime.now();
    }

    /** 리더 확인. 완료된 할 일에만 건다. */
    public void review(Long actorId) {
        this.reviewedBy = actorId;
        this.reviewedAt = OffsetDateTime.now();
        this.updatedAt = OffsetDateTime.now();
    }

    /** 확인만 취소한다. 완료는 그대로 둔다. */
    public void cancelReview() {
        this.reviewedBy = null;
        this.reviewedAt = null;
        this.updatedAt = OffsetDateTime.now();
    }

    public boolean isDone() {
        return status == TaskStatus.DONE;
    }

    public boolean isReviewed() {
        return reviewedAt != null;
    }

    /** 상시 업무는 마감이 없어 재계산 대상이 아니다. */
    public boolean hasDueDate() {
        return dueDate != null;
    }
}