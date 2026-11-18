package com.axportal.task;

import com.axportal.common.dto.PageResponse;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.course.CourseQueryService;
import com.axportal.course.CourseScope;
import com.axportal.course.CourseScopeResolver;
import com.axportal.course.CourseRepository;
import com.axportal.course.domain.Course;
import com.axportal.holiday.HolidayRepository;
import com.axportal.task.domain.CompletionLog;
import com.axportal.task.domain.DeadlineState;
import com.axportal.task.domain.Task;
import com.axportal.task.domain.TaskAssignee;
import com.axportal.task.domain.TaskStatus;
import com.axportal.task.dto.CompletionLogResponse;
import com.axportal.task.dto.TaskDetailResponse;
import com.axportal.task.dto.TaskResponse;
import com.axportal.task.schedule.DueDateCalculator;
import com.axportal.task.schedule.Holidays;
import com.axportal.template.TaskTemplateRepository;
import com.axportal.template.domain.TaskTemplate;
import com.axportal.user.UserRepository;
import com.axportal.user.domain.User;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * TSK01 내 할 일, TSK02 과정별 할 일, TSK03 상세.
 *
 * 과정이 보이면 그 과정의 할 일도 보인다. 리더는 자기 조직 과정이면 영역을 가리지
 * 않고 보기 때문이다(운영 측 답변 2026-10-30 1번). 그래서 범위 판정은
 * CourseQueryService에 맡기고 여기서 다시 영역으로 좁히지 않는다.
 *
 * deadlineState와 permissions는 저장값이 아니라 여기서 계산한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TaskQueryService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_Q_LENGTH = 200;
    private static final int WITHIN_DAYS = 7;
    private static final Set<String> DEADLINE_STATES =
            Set.of("OVERDUE", "DUE_SOON", "WITHIN_7_DAYS", "NORMAL", "NO_DUE");

    /**
     * 마감 임박으로 볼 영업일 수.
     *
     * 원래는 settings의 due_soon_days다. 설정 API(F20)가 권장 기능이라 아직 없어
     * 설정값으로 둔다. F20이 붙으면 이 필드를 설정 조회로 바꾸면 되고 쓰는 쪽은
     * 그대로다.
     */
    @Value("${app.task.due-soon-days:3}")
    private int dueSoonDays;

    private final TaskRepository taskRepository;
    private final TaskAssigneeRepository taskAssigneeRepository;
    private final CompletionLogRepository completionLogRepository;
    private final CourseRepository courseRepository;
    private final TaskTemplateRepository templateRepository;
    private final UserRepository userRepository;
    private final HolidayRepository holidayRepository;
    /** 오늘 날짜는 서버 시간대가 아니라 이 시계로 정한다. KST로 고정돼 있다(TimeConfig). */
    private final Clock clock;
    private final CourseQueryService courseQueryService;
    private final CourseScopeResolver scopeResolver;
    private final RoleRanker roleRanker;

    /** TSK01. businessId는 필수다. */
    public PageResponse<TaskResponse> listMine(Long actorId, String businessId, String courseId,
                                               String status, String deadlineState, String scope,
                                               String q, LocalDate from, LocalDate to,
                                               int page, int size) {
        requirePaging(page, size);
        Long business = queryId(businessId);
        Bounds bounds = bounds();

        Page<Task> found = taskRepository.searchMine(
                business,
                actorId,
                allAreas(scope),
                courseId == null ? null : queryId(courseId),
                taskStatus(status),
                keywordPattern(q),
                from,
                to,
                deadlineStateFilter(deadlineState),
                bounds.today(),
                bounds.dueSoonUntil(),
                bounds.within7Days(),
                PageRequest.of(page - 1, size));

        return PageResponse.of(found, toResponses(actorId, found.getContent(), bounds));
    }

    /** TSK02. 과정을 볼 수 있는지 먼저 검사한다. */
    public PageResponse<TaskResponse> listByCourse(Long actorId, String courseId, String areaId,
                                                   String status, String q, int page, int size) {
        requirePaging(page, size);
        Course course = courseRepository.findById(queryId(courseId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        courseQueryService.requireVisible(actorId, course);

        Page<Task> found = taskRepository.searchByCourse(
                course.getId(),
                areaId == null ? null : queryId(areaId),
                taskStatus(status),
                keywordPattern(q),
                PageRequest.of(page - 1, size));

        return PageResponse.of(found, toResponses(actorId, found.getContent(), bounds()));
    }

    /** TSK03. 할 일 하나와 지우지 않고 쌓인 이력. */
    public TaskDetailResponse get(Long actorId, String taskId) {
        Task task = taskRepository.findById(queryId(taskId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        Course course = courseRepository.findById(task.getCourseId())
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        courseQueryService.requireVisible(actorId, course);

        TaskResponse response = describe(actorId, task);
        List<CompletionLog> logs =
                completionLogRepository.findByTaskIdOrderByCreatedAtAscIdAsc(task.getId());
        return new TaskDetailResponse(response, toLogResponses(task, logs));
    }

    /**
     * 할 일 하나를 응답 모양으로 바꾼다. 처리 API가 바뀐 할 일을 돌려줄 때 쓴다.
     * 목록과 같은 코드를 타야 deadlineState와 permissions가 갈리지 않는다.
     */
    public TaskResponse describe(Long actorId, Task task) {
        return toResponses(actorId, List.of(task), bounds()).get(0);
    }

    // =====================================================
    // 응답 만들기
    // =====================================================

    /**
     * 할 일마다 과정·템플릿·담당자를 따로 읽지 않도록 한 페이지분을 한 번에 모은다.
     * 목록 한 쪽에 할 일이 스무 건이면 그만큼 쿼리가 늘어난다.
     */
    private List<TaskResponse> toResponses(Long actorId, List<Task> tasks, Bounds bounds) {
        if (tasks.isEmpty()) {
            return List.of();
        }

        Map<Long, Course> courses = byId(courseRepository.findAllById(
                tasks.stream().map(Task::getCourseId).distinct().toList()), Course::getId);
        Map<Long, TaskTemplate> templates = byId(templateRepository.findAllById(
                tasks.stream().map(Task::getTemplateId).filter(java.util.Objects::nonNull)
                        .distinct().toList()), TaskTemplate::getId);

        List<Long> taskIds = tasks.stream().map(Task::getId).toList();
        Map<Long, List<String>> assignees = new LinkedHashMap<>();
        Set<Long> mine = new HashSet<>();
        for (TaskAssignee row : taskAssigneeRepository.findByTaskIdIn(taskIds)) {
            assignees.computeIfAbsent(row.getTaskId(), key -> new ArrayList<>())
                    .add(String.valueOf(row.getUserId()));
            if (row.getUserId().equals(actorId)) {
                mine.add(row.getTaskId());
            }
        }

        // 범위는 사업마다 한 번만 접는다. 한 페이지가 여러 사업에 걸치는 일은 없지만
        // 과정별 조회에서도 같은 코드를 타므로 사업을 키로 둔다
        Map<Long, CourseScope> scopes = new HashMap<>();
        // 취소 권한은 처리한 사람의 등급과 견줘야 한다. 할 일마다 읽지 않도록 한 번에 모은다
        Map<Long, Map<Long, Integer>> ranks = new HashMap<>();
        Map<Long, Integer> actorRanks = new HashMap<>();

        List<TaskResponse> responses = new ArrayList<>(tasks.size());
        for (Task task : tasks) {
            Long businessId = task.getBusinessId();
            Course course = courses.get(task.getCourseId());
            CourseScope scope = scopes.computeIfAbsent(businessId,
                    key -> scopeResolver.resolve(actorId, key));
            Map<Long, Integer> completerRanks = ranks.computeIfAbsent(businessId,
                    key -> roleRanker.ranksOf(completersOf(tasks, key), key));
            int actorRank = actorRanks.computeIfAbsent(businessId,
                    key -> roleRanker.rankOf(actorId, key));

            // 미완료 할 일은 처리한 사람이 없다. Map.of()에 null 키를 물으면 터진다
            int completerRank = task.getCompletedBy() == null
                    ? RoleRanker.NONE
                    : completerRanks.getOrDefault(task.getCompletedBy(), RoleRanker.NONE);

            responses.add(toResponse(task, course, templates.get(task.getTemplateId()),
                    assignees.getOrDefault(task.getId(), List.of()),
                    mine.contains(task.getId()), scope, actorId, actorRank,
                    completerRank, bounds));
        }
        return responses;
    }

    private static List<Long> completersOf(List<Task> tasks, Long businessId) {
        return tasks.stream()
                .filter(task -> businessId.equals(task.getBusinessId()))
                .map(Task::getCompletedBy)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
    }

    private TaskResponse toResponse(Task task, Course course, TaskTemplate template,
                                    List<String> assigneeIds, boolean assignedToMe,
                                    CourseScope scope, Long actorId, int actorRank,
                                    int completerRank, Bounds bounds) {
        return new TaskResponse(
                String.valueOf(task.getId()),
                String.valueOf(task.getBusinessId()),
                String.valueOf(task.getCourseId()),
                course == null ? null : course.getName(),
                task.getTemplateId() == null ? null : String.valueOf(task.getTemplateId()),
                template == null ? null : template.getName(),
                task.getTitle(),
                String.valueOf(task.getAreaId()),
                assigneeIds,
                task.getCycleNo(),
                task.getCycleStart(),
                task.getCycleEnd(),
                task.getBaseDate(),
                task.getOffsetDays(),
                task.getRawDate(),
                task.getDueDate(),
                task.getShiftReasons(),
                task.getStatus(),
                deadlineState(task, bounds),
                task.isNeedsReview(),
                idOrNull(task.getCompletedBy()),
                task.getCompletedAt(),
                idOrNull(task.getReviewedBy()),
                task.getReviewedAt(),
                idOrNull(task.getDocumentId()),
                task.getVersion(),
                task.getUpdatedAt(),
                permissions(task, course, assignedToMe, scope, actorId,
                        actorRank, completerRank));
    }

    /**
     * 위에서부터 먼저 걸리는 것으로 정한다.
     * 완료한 할 일은 늦게 끝냈어도 NORMAL이다(명세 15절). 이미 끝난 일이라 재촉할
     * 이유가 없다.
     */
    private DeadlineState deadlineState(Task task, Bounds bounds) {
        LocalDate dueDate = task.getDueDate();
        if (dueDate == null) {
            return DeadlineState.NO_DUE;
        }
        if (task.isDone()) {
            return DeadlineState.NORMAL;
        }
        if (dueDate.isBefore(bounds.today())) {
            return DeadlineState.OVERDUE;
        }
        if (!dueDate.isAfter(bounds.dueSoonUntil())) {
            return DeadlineState.DUE_SOON;
        }
        if (!dueDate.isAfter(bounds.within7Days())) {
            return DeadlineState.WITHIN_7_DAYS;
        }
        return DeadlineState.NORMAL;
    }

    /**
     * 화면이 버튼을 보일지 정하는 값이다. 처리 API도 같은 규칙으로 다시 검사한다.
     * 둘이 어긋나면 버튼을 눌렀는데 403이 나므로 판정을 똑같이 맞춘다.
     */
    private TaskResponse.Permissions permissions(Task task, Course course, boolean assignedToMe,
                                                 CourseScope scope, Long actorId,
                                                 int actorRank, int completerRank) {
        // 상시 업무는 완료 처리가 없다(운영 측 답변 2026-10-30 4번).
        // 열람 전용은 배정돼 있어도 처리하지 못한다. requireAssignee와 기준을 맞춘다
        boolean canComplete = !task.isDone() && task.hasDueDate() && assignedToMe
                && actorRank > RoleRanker.NONE;

        // 폐쇄 조직 과정은 다른 조직 리더가 조회만 하고 처리는 못 한다(명세 TSK06).
        // 조회 범위가 아니라 처리 범위로 본다. 열람 전용의 조직은 조회 범위에만 있다
        boolean ownOrgUnit = course != null && scope.canActOn(course.getOrgUnitId());

        // 처리한 사람 본인이거나, 그 과정 조직의 한 단계 위 역할이어야 한다
        // (운영 측 답변 2026-10-30 2번)
        boolean canCancel = task.isDone()
                && (actorId.equals(task.getCompletedBy())
                || (ownOrgUnit && actorRank > completerRank));

        boolean canReview = task.isDone() && task.isNeedsReview() && !task.isReviewed()
                && ownOrgUnit;

        return new TaskResponse.Permissions(canComplete, canCancel, canReview);
    }

    /**
     * reviewedAt은 저장 컬럼이 아니라 이력을 훑어 만드는 값이다(명세 15절).
     * COMPLETE 이벤트에만 붙고, 그 완료 뒤에 온 REVIEW의 시각이다. 그 사이에
     * 완료 취소가 있었으면 null로 둔다.
     */
    private List<CompletionLogResponse> toLogResponses(Task task, List<CompletionLog> logs) {
        OffsetDateTime[] reviewedAt = new OffsetDateTime[logs.size()];
        int lastComplete = -1;
        for (int i = 0; i < logs.size(); i++) {
            switch (logs.get(i).getAction()) {
                case COMPLETE -> lastComplete = i;
                case REVIEW -> {
                    if (lastComplete >= 0) {
                        reviewedAt[lastComplete] = logs.get(i).getCreatedAt();
                    }
                }
                case CANCEL -> {
                    if (lastComplete >= 0) {
                        reviewedAt[lastComplete] = null;
                    }
                    lastComplete = -1;
                }
                case REVIEW_CANCEL -> {
                    if (lastComplete >= 0) {
                        reviewedAt[lastComplete] = null;
                    }
                }
                case NOTE -> {
                    // 완료 회차와 무관한 기록이다
                }
            }
        }

        Map<Long, String> names = actorNames(logs);
        List<CompletionLogResponse> responses = new ArrayList<>(logs.size());
        for (int i = 0; i < logs.size(); i++) {
            CompletionLog log = logs.get(i);
            responses.add(new CompletionLogResponse(
                    String.valueOf(log.getId()),
                    String.valueOf(log.getTaskId()),
                    String.valueOf(log.getCourseId()),
                    task.getTitle(),
                    log.getAction(),
                    log.getActedAs().name(),
                    new CompletionLogResponse.Actor(
                            String.valueOf(log.getActorId()),
                            names.get(log.getActorId())),
                    log.getCreatedAt(),
                    log.getMemo(),
                    log.getRawDate(),
                    log.getDueDate(),
                    reviewedAt[i]));
        }
        return responses;
    }

    private Map<Long, String> actorNames(List<CompletionLog> logs) {
        List<Long> ids = logs.stream().map(CompletionLog::getActorId).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> names = new HashMap<>();
        for (User user : userRepository.findAllById(ids)) {
            names.put(user.getId(), user.getName());
        }
        return names;
    }

    // =====================================================
    // 입력 다듬기
    // =====================================================

    /** 마감 상태를 가를 경계 날짜. 요청 한 번에 한 벌만 구한다. */
    private record Bounds(LocalDate today, LocalDate dueSoonUntil, LocalDate within7Days) {
    }

    private Bounds bounds() {
        LocalDate today = LocalDate.now(clock);
        // 임박 경계를 영업일로 세려면 그 구간의 쉬는 날이 필요하다. 넉넉히 읽어 둔다
        LocalDate until = today.plusDays(Math.max(30L, dueSoonDays * 3L));
        Holidays holidays = Holidays.from(holidayRepository.findByDateBetween(today, until));
        return new Bounds(today,
                DueDateCalculator.businessDaysAfter(today, dueSoonDays, holidays),
                today.plusDays(WITHIN_DAYS));
    }

    private void requirePaging(int page, int size) {
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }

    /** 기본은 담당 영역만 본다(명세 TSK01). */
    private boolean allAreas(String scope) {
        if (scope == null || scope.isBlank()) {
            return false;
        }
        String value = scope.trim().toUpperCase(Locale.ROOT);
        if (value.equals("ASSIGNED_AREAS")) {
            return false;
        }
        if (value.equals("ALL_AREAS")) {
            return true;
        }
        throw new ApiException(ErrorCode.INVALID_QUERY);
    }

    private TaskStatus taskStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return TaskStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }

    private String deadlineStateFilter(String deadlineState) {
        if (deadlineState == null || deadlineState.isBlank()) {
            return null;
        }
        String value = deadlineState.trim().toUpperCase(Locale.ROOT);
        if (!DEADLINE_STATES.contains(value)) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        return value;
    }

    /**
     * 찾을 말을 소문자 LIKE 패턴으로 바꾼다.
     * concat으로 붙이면 값이 null일 때 파라미터 타입이 정해지지 않아 Postgres가
     * bytea로 읽고 lower()에 넣을 수 없다고 거부한다.
     */
    private String keywordPattern(String q) {
        if (q == null) {
            return null;
        }
        String trimmed = q.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_Q_LENGTH) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        return "%" + trimmed.toLowerCase(Locale.ROOT) + "%";
    }

    private static <T> Map<Long, T> byId(Collection<T> rows,
                                         java.util.function.Function<T, Long> id) {
        Map<Long, T> byId = new HashMap<>();
        for (T row : rows) {
            byId.put(id.apply(row), row);
        }
        return byId;
    }

    private static String idOrNull(Long value) {
        return value == null ? null : String.valueOf(value);
    }

    /** 쿼리 파라미터와 경로 변수는 400이다(명세 1.3). */
    private Long queryId(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException | NullPointerException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }
}