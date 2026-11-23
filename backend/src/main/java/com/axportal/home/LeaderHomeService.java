package com.axportal.home;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.course.CourseRepository;
import com.axportal.course.CourseScope;
import com.axportal.course.CourseScopeResolver;
import com.axportal.course.domain.Course;
import com.axportal.task.DeadlineBounds;
import com.axportal.task.DeadlineBoundsProvider;
import com.axportal.task.RoleRanker;
import com.axportal.task.domain.CompletionLog;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * HOM02 리더 홈. 리더 이상이 자기 범위의 진행을 숫자로 접어 본다.
 *
 * 범위는 처리 기록 피드(HOM03)와 같은 CourseScopeResolver로 접는다. 마감 없는 상시
 * 업무는 건수와 진행률에서 뺀다(운영 측 답변 2026-10-30 4번).
 *
 * 명세가 열어 둔 부분은 이렇게 정했다(명세 17절 "주별 초과 건수의 스냅샷 시점,
 * 진행률 분모는 미확정").
 *   - counts와 courseProgress는 지금 시점이다. from·to는 weeklyOverdue 기간에만 쓴다.
 *   - 주는 월~일(KST)이다. 한 주의 값은 그 주의 마지막 날 끝 시점에, 마감일이 그날보다
 *     앞서고 아직 끝나지 않은 할 일 수다. 지금 시점의 지연(마감일이 오늘보다 앞섬)과
 *     같은 기준이라, 진행 중인 주의 값은 counts.overdue와 같다.
 *   - 그 시점의 완료 여부는 완료·완료 취소 기록으로 되짚는다. 마감일은 지금 값을 쓰므로
 *     휴일 재계산으로 마감이 바뀐 과거 주는 당시와 다를 수 있다.
 *   - 과정 진행률의 분모는 상시 업무를 뺀 할 일 수다.
 *   - 과정은 진행률이 낮은 순이고, 할 일이 없는 과정은 맨 뒤다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LeaderHomeService {

    private static final int DEFAULT_WEEKS = 8;
    private static final int MAX_WEEKS = 52;
    private static final int MAX_COURSES = 100;
    /** IN 절에 한 번에 넘기는 id 수. Postgres의 바인드 파라미터 한도를 넘지 않게 나눈다. */
    private static final int ID_CHUNK = 1000;
    private static final Collection<Long> NO_ORG_UNITS = List.of(-1L);
    private static final Collection<CompletionLog.Action> DONE_EVENTS =
            EnumSet.of(CompletionLog.Action.COMPLETE, CompletionLog.Action.CANCEL);

    private final HomeTaskRepository homeTaskRepository;
    private final CourseRepository courseRepository;
    private final DeadlineBoundsProvider boundsProvider;
    private final CourseScopeResolver scopeResolver;
    private final RoleRanker roleRanker;
    private final Clock clock;

    public LeaderHomeResponse get(Long actorId, String businessId, String orgUnitId,
                                  String areaId, LocalDate from, LocalDate to) {
        Long business = queryId(businessId);
        Long orgUnit = orgUnitId == null ? null : queryId(orgUnitId);
        Long area = areaId == null ? null : queryId(areaId);
        if (from != null && to != null && from.isAfter(to)) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }

        DeadlineBounds bounds = boundsProvider.current();
        LocalDate today = bounds.today();
        LocalDate currentWeek = mondayOf(today);
        // 아직 오지 않은 주는 값이 없으므로 이번 주까지만 낸다
        LocalDate endWeek = to == null || mondayOf(to).isAfter(currentWeek)
                ? currentWeek : mondayOf(to);
        LocalDate startWeek = from == null
                ? endWeek.minusWeeks(DEFAULT_WEEKS - 1L) : mondayOf(from);
        if (ChronoUnit.WEEKS.between(startWeek, endWeek) + 1 > MAX_WEEKS) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }

        if (roleRanker.rankOf(actorId, business) < RoleRanker.LEADER) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        CourseScope scope = scopeResolver.resolve(actorId, business);

        List<LeaderTaskRow> rows = homeTaskRepository.findForLeader(
                business,
                actorId,
                scope.allOrgUnits(),
                scope.nonClosedAll(),
                scope.orgUnitIds().isEmpty() ? NO_ORG_UNITS : scope.orgUnitIds(),
                scope.closedOrgUnits(),
                scope.assigned(),
                scope.leaderAreaIds().isEmpty() ? NO_ORG_UNITS : scope.leaderAreaIds(),
                orgUnit,
                area);

        int total = 0;
        int done = 0;
        int overdue = 0;
        int dueSoon = 0;
        int awaitingReview = 0;
        Map<Long, int[]> perCourse = new LinkedHashMap<>(); // [total, done, awaitingReview]
        for (LeaderTaskRow row : rows) {
            int[] sums = perCourse.computeIfAbsent(row.courseId(), key -> new int[3]);
            if (row.dueDate() == null) {
                continue;
            }
            total++;
            sums[0]++;
            if (row.done()) {
                done++;
                sums[1]++;
                if (row.awaitingReview()) {
                    awaitingReview++;
                    sums[2]++;
                }
                continue;
            }
            if (row.dueDate().isBefore(today)) {
                overdue++;
            } else if (!row.dueDate().isAfter(bounds.dueSoonUntil())) {
                dueSoon++;
            }
        }

        List<CourseAggregate> courses = aggregateCourses(perCourse);
        boolean hasMore = courses.size() > MAX_COURSES;
        List<LeaderHomeResponse.CourseProgress> courseProgress = courses.stream()
                .limit(MAX_COURSES)
                .map(CourseAggregate::toProgress)
                .toList();

        return new LeaderHomeResponse(
                new LeaderHomeResponse.Counts(total, done, overdue, dueSoon, awaitingReview),
                courseProgress,
                hasMore,
                weeklyOverdue(rows, startWeek, endWeek, today));
    }

    private List<CourseAggregate> aggregateCourses(Map<Long, int[]> perCourse) {
        Map<Long, String> names = new HashMap<>();
        for (Course course : courseRepository.findAllById(perCourse.keySet())) {
            names.put(course.getId(), course.getName());
        }
        List<CourseAggregate> courses = new ArrayList<>(perCourse.size());
        perCourse.forEach((id, sums) ->
                courses.add(new CourseAggregate(id, names.get(id), sums[0], sums[1], sums[2])));
        courses.sort(Comparator.comparing((CourseAggregate course) -> course.total() == 0)
                .thenComparingDouble(CourseAggregate::rate)
                .thenComparing(CourseAggregate::name, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(CourseAggregate::id));
        return courses;
    }

    /**
     * 주마다 "그 시점에 마감이 지났는데 끝나지 않은" 할 일 수를 센다.
     * 진행 중인 주는 지금 시점(현재 완료 상태), 지난 주는 그 주의 마지막 날 끝 시점
     * (완료·취소 기록으로 되짚음)이다.
     * 그 시점에 아직 없던 할 일(생성이 그 뒤)은 세지 않는다.
     */
    private List<LeaderHomeResponse.WeeklyPoint> weeklyOverdue(List<LeaderTaskRow> rows,
                                                               LocalDate startWeek,
                                                               LocalDate endWeek,
                                                               LocalDate today) {
        if (startWeek.isAfter(endWeek)) {
            return List.of();
        }
        Map<Long, List<TaskEventRow>> events = loadEvents(rows);
        ZoneId zone = clock.getZone();
        OffsetDateTime now = OffsetDateTime.now(clock);

        List<LeaderHomeResponse.WeeklyPoint> points = new ArrayList<>();
        for (LocalDate weekStart = startWeek; !weekStart.isAfter(endWeek);
             weekStart = weekStart.plusWeeks(1)) {
            LocalDate weekEnd = weekStart.plusDays(6);
            boolean ongoing = !weekEnd.isBefore(today);
            LocalDate snapshotDate = ongoing ? today : weekEnd;
            OffsetDateTime at = ongoing
                    ? now : weekEnd.plusDays(1).atStartOfDay(zone).toOffsetDateTime();

            int overdue = 0;
            for (LeaderTaskRow row : rows) {
                if (row.dueDate() == null
                        || !row.dueDate().isBefore(snapshotDate)
                        || !row.createdAt().isBefore(at)) {
                    continue;
                }
                // 진행 중인 주는 지금 시점이라 현재 상태로 센다. 처리 기록 없이 완료된 행이 있어도
                // counts.overdue와 어긋나지 않는다.
                boolean done = ongoing ? row.done() : doneAt(events.get(row.id()), at);
                if (!done) {
                    overdue++;
                }
            }
            points.add(new LeaderHomeResponse.WeeklyPoint(weekStart, weekEnd, overdue));
        }
        return points;
    }

    /** 마감이 있는 할 일의 완료·완료 취소 기록을 할 일별로 모은다. */
    private Map<Long, List<TaskEventRow>> loadEvents(List<LeaderTaskRow> rows) {
        List<Long> ids = rows.stream()
                .filter(row -> row.dueDate() != null)
                .map(LeaderTaskRow::id)
                .toList();
        Map<Long, List<TaskEventRow>> events = new HashMap<>();
        for (int from = 0; from < ids.size(); from += ID_CHUNK) {
            List<Long> chunk = ids.subList(from, Math.min(from + ID_CHUNK, ids.size()));
            for (TaskEventRow event : homeTaskRepository.findEvents(chunk, DONE_EVENTS)) {
                events.computeIfAbsent(event.taskId(), key -> new ArrayList<>()).add(event);
            }
        }
        return events;
    }

    /** 그 시점까지의 마지막 완료·취소 기록이 완료면 끝난 것이다. 기록이 없으면 끝나지 않았다. */
    private static boolean doneAt(List<TaskEventRow> events, OffsetDateTime at) {
        if (events == null) {
            return false;
        }
        boolean done = false;
        for (TaskEventRow event : events) {
            if (event.createdAt().isAfter(at)) {
                break;
            }
            done = event.action() == CompletionLog.Action.COMPLETE;
        }
        return done;
    }

    private static LocalDate mondayOf(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /** 쿼리 파라미터는 400이다(명세 1.3). */
    private Long queryId(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException | NullPointerException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }

    private record CourseAggregate(Long id, String name, int total, int done, int awaitingReview) {

        double rate() {
            return total == 0 ? 0 : (double) done / total;
        }

        LeaderHomeResponse.CourseProgress toProgress() {
            return new LeaderHomeResponse.CourseProgress(
                    String.valueOf(id), name, total, done, awaitingReview, rate());
        }
    }
}