package com.axportal.home;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.course.CourseRepository;
import com.axportal.course.CourseScopeResolver;
import com.axportal.course.domain.Course;
import com.axportal.task.DeadlineBounds;
import com.axportal.task.DeadlineBoundsProvider;
import com.axportal.task.RoleRanker;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * HOM01 담당자 홈. 내가 담당자로 걸린 할 일을 숫자로 접어 보여 준다.
 *
 * 건수 기준은 내 할 일(TSK01)의 deadlineState와 같다. 완료한 할 일은 건수에서 빠지고,
 * 마감 없는 상시 업무는 noDue로만 센다. 과정별 total·done·overdue는 상시 업무를 뺀
 * 값이다(운영 측 답변 2026-10-30 4번: 상시 업무는 진행률에서 제외).
 *
 * 담당자 역할 이상이면 부를 수 있다. 열람 전용은 403이다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AssigneeHomeService {

    private final HomeTaskRepository homeTaskRepository;
    private final CourseRepository courseRepository;
    private final DeadlineBoundsProvider boundsProvider;
    private final RoleRanker roleRanker;
    private final CourseScopeResolver scopeResolver;

    public AssigneeHomeResponse get(Long actorId, String businessId) {
        Long business = queryId(businessId);
        if (roleRanker.rankOf(actorId, business) < RoleRanker.ASSIGNEE) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }

        DeadlineBounds bounds = boundsProvider.current();
        List<MyTaskRow> rows = homeTaskRepository.findMine(business, actorId,
                scopeResolver.resolve(actorId, business).closedVisible());

        int overdue = 0;
        int dueSoon = 0;
        int within7 = 0;
        int noDue = 0;
        Map<Long, int[]> perCourse = new LinkedHashMap<>(); // [total, done, overdue]
        for (MyTaskRow row : rows) {
            int[] sums = perCourse.computeIfAbsent(row.courseId(), key -> new int[3]);
            if (row.dueDate() == null) {
                noDue++;
                continue;
            }
            sums[0]++;
            if (row.done()) {
                sums[1]++;
                continue;
            }
            if (row.dueDate().isBefore(bounds.today())) {
                overdue++;
                sums[2]++;
            } else if (!row.dueDate().isAfter(bounds.dueSoonUntil())) {
                dueSoon++;
            } else if (!row.dueDate().isAfter(bounds.within7Days())) {
                within7++;
            }
        }

        Map<Long, String> names = new HashMap<>();
        for (Course course : courseRepository.findAllById(perCourse.keySet())) {
            names.put(course.getId(), course.getName());
        }
        List<AssigneeHomeResponse.CourseSummary> courses = perCourse.entrySet().stream()
                .map(entry -> new AssigneeHomeResponse.CourseSummary(
                        String.valueOf(entry.getKey()),
                        names.get(entry.getKey()),
                        entry.getValue()[0],
                        entry.getValue()[1],
                        entry.getValue()[2]))
                .sorted(Comparator.comparingInt(AssigneeHomeResponse.CourseSummary::overdue)
                        .reversed()
                        .thenComparing(AssigneeHomeResponse.CourseSummary::name,
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(AssigneeHomeResponse.CourseSummary::id))
                .toList();

        return new AssigneeHomeResponse(
                new AssigneeHomeResponse.Counts(overdue, dueSoon, within7, noDue), courses);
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