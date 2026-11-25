package com.axportal.task;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.course.CourseScope;
import com.axportal.course.CourseScopeResolver;
import com.axportal.course.CourseRepository;
import com.axportal.course.domain.Course;
import com.axportal.holiday.HolidayRepository;
import com.axportal.lookup.OrgUnitRepository;
import com.axportal.lookup.domain.OrgUnit;
import com.axportal.notification.NotificationService;
import com.axportal.task.TaskGenerator.CourseSchedule;
import com.axportal.task.TaskGenerator.DateRange;
import com.axportal.task.domain.CompletionLog;
import com.axportal.task.domain.Task;
import com.axportal.task.domain.TaskStatus;
import com.axportal.task.dto.TaskCancelRequest;
import com.axportal.task.dto.TaskCompleteRequest;
import com.axportal.task.dto.TaskResponse;
import com.axportal.task.dto.TaskReviewRequest;
import com.axportal.task.schedule.Holidays;
import java.time.OffsetDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * TSK04 완료, TSK05 완료 취소, TSK06 리더 확인.
 *
 * 처리 기록은 지우지 않고 쌓는다(명세 F06). 완료를 취소해도 앞선 완료 기록은
 * 남고 취소 기록이 한 줄 더 붙는다.
 *
 * 멱등성은 이 서비스가 아니라 IdempotentTaskCommand가 맡는다. 이 서비스는 호출마다
 * 자기 트랜잭션을 열고, 멱등 저장소는 트랜잭션 밖에서 문장마다 바로 커밋되어야 하기
 * 때문이다. 명세 17절이 단건 요청의 재시도 보장을 미확정으로 두었지만 일괄 확인(HOM04)과
 * 같은 방식으로 적용했다. 동시 처리는 version으로 막는다.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class TaskCommandService {

    private final TaskRepository taskRepository;
    private final TaskAssigneeRepository taskAssigneeRepository;
    private final CompletionLogRepository completionLogRepository;
    private final CourseRepository courseRepository;
    private final HolidayRepository holidayRepository;
    private final RoleRanker roleRanker;
    private final CourseScopeResolver scopeResolver;
    private final OrgUnitRepository orgUnitRepository;
    private final TaskQueryService taskQueryService;
    private final NotificationService notificationService;

    /**
     * TSK04. 미완료에서만 완료로 간다.
     *
     * 마감 없는 상시 업무는 완료하지 않는다(운영 측 답변 2026-10-30 4번).
     * "주간 공지 확인"처럼 끝나지 않는 일이라 계속 열어 두고 메모만 쌓는다.
     */
    public TaskResponse complete(Long actorId, String taskId, TaskCompleteRequest request) {
        Task task = find(taskId);
        requireAssignee(actorId, task);

        if (!task.hasDueDate()) {
            throw new ApiException(ErrorCode.INVALID_TASK_STATE);
        }
        // 이미 완료됐는지를 version보다 먼저 본다. 둘이 같은 화면을 보다가 한 명이
        // 먼저 완료하면 version이 올라가는데, 순서를 거꾸로 두면 늦은 쪽이
        // VERSION_CONFLICT를 받는다. 명세 TSK04가 정한 코드는 ALREADY_COMPLETED다
        if (task.isDone()) {
            throw new ApiException(ErrorCode.ALREADY_COMPLETED);
        }
        requireVersion(task, request.version());

        OffsetDateTime now = OffsetDateTime.now();
        if (taskRepository.completeIfOpen(task.getId(), actorId, now, TaskStatus.DONE) == 0) {
            // 정말 같은 순간에 들어온 경우다. 위 isDone으로는 못 걸러 여기서 가른다
            throw new ApiException(ErrorCode.ALREADY_COMPLETED);
        }

        Task completed = find(taskId);
        log(completed, CompletionLog.Action.COMPLETE, actorId, trimToNull(request.memo()));
        return taskQueryService.describe(actorId, completed);
    }

    /**
     * TSK05. 완료를 되돌린다.
     *
     * 리더 확인도 함께 풀리고(명세 16절), 마감은 지금 과정 일정으로 다시 계산한다.
     * 완료된 동안 과정 기간이 바뀌었으면 그때는 원 마감을 지켰기 때문이다.
     */
    public TaskResponse cancel(Long actorId, String taskId, TaskCancelRequest request) {
        Task task = find(taskId);

        // 상태를 version보다 먼저 본다. 둘이 같이 취소하면 늦은 쪽이 받아야 할 코드는
        // VERSION_CONFLICT가 아니라 INVALID_TASK_STATE다(명세 TSK05)
        if (!task.isDone()) {
            throw new ApiException(ErrorCode.INVALID_TASK_STATE);
        }
        requireVersion(task, request.version());
        requireCancelPermission(actorId, task);

        // 취소 사유는 취소 기록에 남는다. 앞선 완료 기록과 확인 기록은 지우지 않는다
        log(task, CompletionLog.Action.CANCEL, actorId, request.memo().trim());
        task.cancelComplete();
        reschedule(task);

        taskRepository.saveAndFlush(task);
        return taskQueryService.describe(actorId, task);
    }

    /** TSK06. 완료됐고 확인이 필요한 할 일만 확인한다. */
    public TaskResponse review(Long actorId, String taskId, TaskReviewRequest request) {
        Task task = find(taskId);

        if (!task.isDone() || !task.isNeedsReview()) {
            throw new ApiException(ErrorCode.INVALID_TASK_STATE);
        }
        // 완료와 같은 이유로 version보다 먼저 본다(명세 TSK06)
        if (task.isReviewed()) {
            throw new ApiException(ErrorCode.ALREADY_REVIEWED);
        }
        requireVersion(task, request.version());
        requireReviewPermission(actorId, task);

        OffsetDateTime now = OffsetDateTime.now();
        if (taskRepository.reviewIfNotReviewed(task.getId(), actorId, now, TaskStatus.DONE) == 0) {
            throw new ApiException(ErrorCode.ALREADY_REVIEWED);
        }

        Task reviewed = find(taskId);
        log(reviewed, CompletionLog.Action.REVIEW, actorId, null);
        notificationService.notifyApproved(reviewed, actorId);
        return taskQueryService.describe(actorId, reviewed);
    }

    // =====================================================
    // 권한
    // =====================================================

    /**
     * 완료는 그 할 일의 담당자만 한다. 과정을 볼 수 있다고 처리까지 되는 것은 아니다.
     *
     * 배정돼 있어도 열람 전용이면 막는다. 쓰기 요청은 서버에서 거부한다는 규칙이고
     * (F28, 공통 세트 P03), 열람 전용은 위계 밖이라 등급이 0이다.
     */
    private void requireAssignee(Long actorId, Task task) {
        if (!taskAssigneeRepository.existsByTaskIdAndUserId(task.getId(), actorId)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        if (roleRanker.rankOf(actorId, task.getBusinessId()) == RoleRanker.NONE) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
    }

    /**
     * 담당자가 처리한 완료는 리더와 관리자가, 리더가 처리한 완료는 관리자가, 관리자가
     * 처리한 완료는 관리자가 취소한다. 처리한 사람 본인이라는 이유만으로는 취소하지
     * 못한다(질의응답 22번 표). 판정은 RoleRanker.canCancelCompletion이다.
     *
     * 명세 TSK05의 권한 칸은 "해당 담당자"로만 적혀 있어 질의응답이 더 구체적이다.
     *
     * 취소하는 사람은 그 할 일이 처리 범위 안이어야 한다. 등급만 보면 다른
     * 조직 리더도 통과해 버린다. 명세 TSK05가 "본인 담당 범위 내 취소"라고 둔 것이다.
     */
    private void requireCancelPermission(Long actorId, Task task) {
        int actor = roleRanker.rankOf(actorId, task.getBusinessId());
        int completer = roleRanker.rankOf(task.getCompletedBy(), task.getBusinessId());
        if (!RoleRanker.canCancelCompletion(actor, completer)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        requireActable(actorId, task);
    }

    /**
     * 확인은 처리 범위 안의 리더나 관리자가 한다. 열람 전용은 조회만 한다.
     * 범위는 requireActable에 적었다(질의응답 15·16번).
     */
    private void requireReviewPermission(Long actorId, Task task) {
        requireActable(actorId, task);
    }

    /**
     * 그 할 일에 처리를 걸 수 있어야 한다(CourseScope.canActOn).
     *
     * 조회가 되는 범위와 처리가 되는 범위는 다르다. 조직 범위 열람 전용의 조직과 영역
     * 리더의 소속 조직은 조회 범위에만 들어간다. 그것만 보면 열람 전용이 리더 확인을
     * 하거나, 영역 리더가 같은 조직의 다른 영역을 확인하게 된다(질의응답 16번: 보기만).
     *
     * 처리 범위는 조직 리더의 조직, 영역 리더의 영역(조직 무관), 리더의 폐쇄 조직이다.
     * 폐쇄 조직은 다른 조직 리더도 확인한다(질의응답 15번). 명세 TSK06의 "확인 금지"보다
     * 질의응답이 우선한다. TaskQueryService.permissions와 같은 판정이다.
     */
    private void requireActable(Long actorId, Task task) {
        Course course = courseRepository.findById(task.getCourseId())
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        boolean closed = orgUnitRepository.findById(course.getOrgUnitId())
                .map(OrgUnit::isPublic)
                .orElse(false);
        CourseScope scope = scopeResolver.resolve(actorId, task.getBusinessId());
        if (scope.canActOn(course.getOrgUnitId(), task.getAreaId(), closed)) {
            return;
        }
        throw new ApiException(ErrorCode.FORBIDDEN);
    }

    // =====================================================
    // 거들기
    // =====================================================

    /**
     * 완료를 되돌린 뒤 지금 과정 일정으로 마감을 다시 잡는다.
     * 과정이 사라졌을 리는 없지만, 없으면 마감을 건드리지 않고 넘어간다.
     */
    private void reschedule(Task task) {
        Course course = courseRepository.findById(task.getCourseId()).orElse(null);
        if (course == null || !task.hasDueDate()) {
            return;
        }
        CourseSchedule schedule = new CourseSchedule(course.getBusinessId(), course.getId(),
                course.getStartDate(), course.getEndDate(), course.isLongCourse());
        List<Task> one = List.of(task);
        DateRange window = TaskRescheduler.holidayWindow(one, schedule);
        Holidays holidays = Holidays.from(
                holidayRepository.findByDateBetween(window.from(), window.to()));
        TaskRescheduler.forSchedule(one, schedule, holidays);
    }

    private void log(Task task, CompletionLog.Action action, Long actorId, String memo) {
        completionLogRepository.save(CompletionLog.of(task, action, actorId, memo));
    }

    private Task find(String taskId) {
        return taskRepository.findById(pathId(taskId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }

    private void requireVersion(Task task, int requested) {
        if (task.getVersion() != requested) {
            throw new ApiException(ErrorCode.VERSION_CONFLICT);
        }
    }

    private static String trimToNull(String memo) {
        if (memo == null) {
            return null;
        }
        String trimmed = memo.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** 경로 변수는 400이다(명세 1.3). */
    private Long pathId(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException | NullPointerException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }
}