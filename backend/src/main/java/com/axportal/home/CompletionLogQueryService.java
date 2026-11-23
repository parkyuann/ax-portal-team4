package com.axportal.home;

import com.axportal.common.dto.PageResponse;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.course.CourseScope;
import com.axportal.course.CourseScopeResolver;
import com.axportal.task.CompletionHistory;
import com.axportal.task.CompletionLogRepository;
import com.axportal.task.RoleRanker;
import com.axportal.task.TaskRepository;
import com.axportal.task.domain.CompletionLog;
import com.axportal.task.domain.Task;
import com.axportal.task.dto.CompletionLogResponse;
import com.axportal.user.UserRepository;
import com.axportal.user.domain.User;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * HOM03 처리 기록 피드. 리더 이상이 자기 범위의 처리 기록을 최신 순으로 본다.
 *
 * 담당자와 열람 전용은 403이다(운영 측 확인 전 잠정). 범위는 과정 목록·할 일과 같은
 * CourseScopeResolver로 접는다. 전체 범위 리더는 조직이 없어 아무것도 보지 못하는데,
 * 다른 화면과 같은 동작이라 그대로 둔다.
 *
 * action을 주지 않으면 다섯 가지를 모두 보여 준다. reviewState는 완료 기록에만
 * 뜻이 있어서 action이 COMPLETE가 아니면 422다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CompletionLogQueryService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final OffsetDateTime EARLIEST = OffsetDateTime.parse("1970-01-01T00:00:00Z");
    private static final OffsetDateTime LATEST = OffsetDateTime.parse("9999-01-01T00:00:00Z");
    private static final Set<String> REVIEW_STATES = Set.of("PENDING", "REVIEWED");
    private static final Collection<Long> NO_ORG_UNITS = List.of(-1L);

    private final CompletionLogRepository logRepository;
    private final TaskRepository taskRepository;
    private final UserRepository userRepository;
    private final CourseScopeResolver scopeResolver;
    private final RoleRanker roleRanker;

    public PageResponse<CompletionLogResponse> list(Long actorId, String businessId,
                                                    String courseId, String action,
                                                    String reviewState, LocalDate from,
                                                    LocalDate to, int page, int size) {
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        Long business = queryId(businessId);
        Long course = courseId == null ? null : queryId(courseId);
        CompletionLog.Action only = parseAction(action);
        String state = parseReviewState(reviewState);
        if (from != null && to != null && from.isAfter(to)) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        if (state != null && only != null && only != CompletionLog.Action.COMPLETE) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }

        if (roleRanker.rankOf(actorId, business) < RoleRanker.LEADER) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        CourseScope scope = scopeResolver.resolve(actorId, business);

        Collection<CompletionLog.Action> actions = state != null
                ? EnumSet.of(CompletionLog.Action.COMPLETE)
                : only != null ? EnumSet.of(only) : EnumSet.allOf(CompletionLog.Action.class);

        Page<CompletionLog> found = logRepository.searchFeed(
                business,
                actorId,
                scope.allOrgUnits(),
                scope.nonClosedAll(),
                scope.orgUnitIds().isEmpty() ? NO_ORG_UNITS : scope.orgUnitIds(),
                scope.closedOrgUnits(),
                scope.assigned(),
                scope.leaderAreaIds().isEmpty() ? NO_ORG_UNITS : scope.leaderAreaIds(),
                course,
                actions,
                state,
                from == null ? EARLIEST : from.atStartOfDay(KST).toOffsetDateTime(),
                to == null ? LATEST : to.plusDays(1).atStartOfDay(KST).toOffsetDateTime(),
                PageRequest.of(page - 1, size));

        return PageResponse.of(found, toResponses(found.getContent()));
    }

    private List<CompletionLogResponse> toResponses(List<CompletionLog> logs) {
        if (logs.isEmpty()) {
            return List.of();
        }
        List<Long> taskIds = logs.stream().map(CompletionLog::getTaskId).distinct().toList();

        Map<Long, String> titles = new HashMap<>();
        for (Task task : taskRepository.findAllById(taskIds)) {
            titles.put(task.getId(), task.getTitle());
        }
        Map<Long, String> names = new HashMap<>();
        List<Long> actorIds = logs.stream().map(CompletionLog::getActorId).distinct().toList();
        for (User user : userRepository.findAllById(actorIds)) {
            names.put(user.getId(), user.getName());
        }

        // reviewedAt은 그 할 일의 전체 이력을 훑어야 나온다. 이번 쪽에 든 기록만으로는 모른다
        Map<Long, List<CompletionLog>> historyByTask = new LinkedHashMap<>();
        for (CompletionLog row : logRepository
                .findByTaskIdInOrderByTaskIdAscCreatedAtAscIdAsc(taskIds)) {
            historyByTask.computeIfAbsent(row.getTaskId(), key -> new ArrayList<>()).add(row);
        }
        Map<Long, OffsetDateTime> reviewedAt = new HashMap<>();
        historyByTask.values().forEach(history ->
                reviewedAt.putAll(CompletionHistory.reviewedAtByLogId(history)));

        List<CompletionLogResponse> responses = new ArrayList<>(logs.size());
        for (CompletionLog log : logs) {
            responses.add(new CompletionLogResponse(
                    String.valueOf(log.getId()),
                    String.valueOf(log.getTaskId()),
                    String.valueOf(log.getCourseId()),
                    titles.get(log.getTaskId()),
                    log.getAction(),
                    log.getActedAs().name(),
                    new CompletionLogResponse.Actor(
                            String.valueOf(log.getActorId()),
                            names.get(log.getActorId())),
                    log.getCreatedAt(),
                    log.getMemo(),
                    log.getRawDate(),
                    log.getDueDate(),
                    reviewedAt.get(log.getId())));
        }
        return responses;
    }

    private CompletionLog.Action parseAction(String action) {
        if (action == null || action.isBlank()) {
            return null;
        }
        try {
            return CompletionLog.Action.valueOf(action.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }

    private String parseReviewState(String reviewState) {
        if (reviewState == null || reviewState.isBlank()) {
            return null;
        }
        String value = reviewState.trim().toUpperCase(Locale.ROOT);
        if (!REVIEW_STATES.contains(value)) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        return value;
    }

    /** 쿼리 파라미터는 400이다(명세 1.3). */
    private Long queryId(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException | NullPointerException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }
}