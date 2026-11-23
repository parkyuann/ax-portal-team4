package com.axportal.course;

import com.axportal.common.dto.PageResponse;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.course.domain.Course;
import com.axportal.course.domain.CourseAssignee;
import com.axportal.course.dto.CourseResponse;
import com.axportal.lookup.AreaRepository;
import com.axportal.lookup.OrgUnitRepository;
import com.axportal.lookup.domain.Area;
import com.axportal.lookup.domain.OrgUnit;
import com.axportal.task.TaskRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CRS01 목록과 CRS02 상세. 활성 세션이면 누구나 부르고, 보이는 범위가 역할마다 갈린다.
 *
 * 범위 판정은 CourseScopeResolver가 한 곳에서 하고 여기서는 그 결과를 쿼리에 넘긴다.
 * 화면에서 버튼을 숨기는 것으로 처리하지 않는다는 원칙에 따라 서버가 매번 검사한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CourseQueryService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_Q_LENGTH = 200;
    private static final Set<String> STATUSES = Set.of("UPCOMING", "ONGOING", "ENDED");

    /**
     * 볼 수 있는 조직(또는 영역)이 하나도 없을 때 넣는 값.
     * 빈 컬렉션을 IN에 넘기면 구현에 따라 깨지는 SQL이 나온다.
     */
    private static final Collection<Long> NO_ORG_UNITS = List.of(-1L);

    private final CourseRepository courseRepository;
    private final CourseAssigneeRepository courseAssigneeRepository;
    private final OrgUnitRepository orgUnitRepository;
    private final AreaRepository areaRepository;
    private final TaskRepository taskRepository;
    private final CourseScopeResolver scopeResolver;
    /** 오늘 날짜는 서버 시간대가 아니라 이 시계로 정한다. KST로 고정돼 있다(TimeConfig). */
    private final Clock clock;

    /** CRS01. businessId는 필수다. */
    public PageResponse<CourseResponse> list(Long actorId, String businessId, String q,
                                             String orgUnitId, String areaId, String status,
                                             int page, int size) {
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        Long business = queryId(businessId);
        CourseScope scope = scopeResolver.resolve(actorId, business);

        Page<Course> found = courseRepository.search(
                business,
                actorId,
                scope.allOrgUnits(),
                scope.nonClosedAll(),
                scope.orgUnitIds().isEmpty() ? NO_ORG_UNITS : scope.orgUnitIds(),
                scope.closedOrgUnits(),
                scope.assigned(),
                scope.leaderAreaIds().isEmpty() ? NO_ORG_UNITS : scope.leaderAreaIds(),
                keywordPattern(q),
                orgUnitId == null ? null : queryId(orgUnitId),
                areaId == null ? null : queryId(areaId),
                normalizeStatus(status),
                LocalDate.now(clock),
                PageRequest.of(page - 1, size));

        Map<Long, List<CourseAssignee>> assignees = assigneesOf(
                found.getContent().stream().map(Course::getId).toList());

        return PageResponse.of(found, found.getContent().stream()
                .map(course -> toResponse(course, assignees.get(course.getId())))
                .toList());
    }

    /**
     * CRS02. 경로로 직접 들어와도 범위를 검사한다.
     *
     * 범위 밖이면 403이다. 명세 17절이 "접근 불가 리소스의 404 적용 범위"를 미확정으로
     * 두고 있어, 없는 과정은 404, 범위 밖은 403으로 갈랐다. 운영 측 확인이 필요하다.
     */
    public CourseResponse get(Long actorId, String courseId) {
        Course course = courseRepository.findById(pathId(courseId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        requireVisible(actorId, course);
        return toResponse(course, courseAssigneeRepository.findByCourseId(course.getId()));
    }

    /**
     * 그 과정에서 볼 수 있는 할 일의 영역. 과정을 볼 수 없으면 403이다.
     * 다른 화면(과정별 할 일, 할 일 상세)이 과정 하나를 볼 수 있는지 물을 때도 쓴다.
     */
    public AreaView requireVisible(Long actorId, Course course) {
        CourseScope scope = scopeResolver.resolve(actorId, course.getBusinessId());
        AreaView view = areaView(scope, actorId, course);
        if (view != null) {
            return view;
        }
        throw new ApiException(ErrorCode.FORBIDDEN);
    }

    /**
     * 과정 하나에 대한 판정. 목록 쿼리(CourseRepository.search)와 같은 규칙이다.
     * 두 군데에 적는 꼴이라 한쪽만 고치지 않도록 같이 본다. 볼 수 없으면 null이다.
     *
     * 과정 전체가 보이는 경우(관리자, 그 조직의 리더·열람 전용, 폐쇄 조직의 리더)는 모든 영역이다.
     * 아니면 영역 단위로만 보인다.
     *   영역 리더   자기 영역의 할 일이 있는 과정에서 그 영역(질의응답 16번)
     *   담당자      배정된 과정에서 배정된 영역. 그 영역이 다른 영역 열람을 허용하면
     *              과정 전체를 본다(11/6 답변, 보는 사람 영역 기준)
     */
    private AreaView areaView(CourseScope scope, Long actorId, Course course) {
        if (scope.allOrgUnits() || scope.orgUnitIds().contains(course.getOrgUnitId())) {
            return AreaView.ALL;
        }
        if (isClosedOrgUnit(course.getOrgUnitId())) {
            // 폐쇄 조직은 리더에게만 열린다. 배정돼 있어도 담당자에게는 보이지 않는다
            return scope.closedOrgUnits() ? AreaView.ALL : null;
        }
        if (scope.nonClosedAll()) {
            return AreaView.ALL;
        }

        Set<Long> areas = new HashSet<>();
        if (!scope.leaderAreaIds().isEmpty()
                && taskRepository.existsByCourseIdAndAreaIdIn(course.getId(), scope.leaderAreaIds())) {
            areas.addAll(scope.leaderAreaIds());
        }
        if (scope.assigned()) {
            List<Long> mine = courseAssigneeRepository.findByCourseIdAndUserId(course.getId(), actorId)
                    .stream().map(CourseAssignee::getAreaId).toList();
            if (areaRepository.findAllById(mine).stream().anyMatch(Area::isAllowCrossAreaRead)) {
                return AreaView.ALL;
            }
            areas.addAll(mine);
        }
        return areas.isEmpty() ? null : new AreaView(false, Set.copyOf(areas));
    }

    /**
     * 과정 안에서 볼 수 있는 할 일의 영역.
     *
     * @param all     과정의 모든 영역
     * @param areaIds all이 아닐 때 볼 수 있는 영역
     */
    public record AreaView(boolean all, Set<Long> areaIds) {

        static final AreaView ALL = new AreaView(true, Set.of());

        public boolean includes(Long areaId) {
            return all || areaIds.contains(areaId);
        }
    }

    /** org_units.is_public은 운영이 끝나 모든 리더에게 공개된 조직을 뜻한다. */
    private boolean isClosedOrgUnit(Long orgUnitId) {
        return orgUnitRepository.findById(orgUnitId)
                .map(OrgUnit::isPublic)
                .orElse(false);
    }

    private Map<Long, List<CourseAssignee>> assigneesOf(List<Long> courseIds) {
        if (courseIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<CourseAssignee>> byCourse = new LinkedHashMap<>();
        for (CourseAssignee row : courseAssigneeRepository.findByCourseIdIn(courseIds)) {
            byCourse.computeIfAbsent(row.getCourseId(), key -> new ArrayList<>()).add(row);
        }
        return byCourse;
    }

    private CourseResponse toResponse(Course course, List<CourseAssignee> assignees) {
        Map<Long, List<String>> byArea = new LinkedHashMap<>();
        if (assignees != null) {
            for (CourseAssignee row : assignees) {
                byArea.computeIfAbsent(row.getAreaId(), key -> new ArrayList<>())
                        .add(String.valueOf(row.getUserId()));
            }
        }
        List<CourseResponse.AssigneeGroup> groups = new ArrayList<>();
        byArea.forEach((areaId, userIds) -> groups.add(
                new CourseResponse.AssigneeGroup(String.valueOf(areaId), userIds)));

        return new CourseResponse(
                String.valueOf(course.getId()),
                String.valueOf(course.getBusinessId()),
                course.getExternalKey(),
                course.getName(),
                course.getStartDate(),
                course.getEndDate(),
                course.getCapacity(),
                course.getLengthType(),
                String.valueOf(course.getOrgUnitId()),
                groups,
                course.getVersion(),
                course.getUpdatedAt(),
                course.getLastImportedAt());
    }

    /**
     * 찾을 말을 소문자 LIKE 패턴으로 바꾼다.
     *
     * 쿼리에서 concat으로 붙이지 않는 이유는 값이 null일 때 그 파라미터의 타입이
     * 정해지지 않아서다. Postgres가 bytea로 읽고 lower()에 넣을 수 없다고 거부한다.
     * 여기서 패턴을 만들어 LIKE의 오른쪽에 바로 두면 문자열로 정해진다.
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

    private String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String value = status.trim().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(value)) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        return value;
    }

    /** 쿼리 파라미터와 경로 변수는 400이다(명세 1.3). */
    private Long queryId(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException | NullPointerException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }

    private Long pathId(String value) {
        return queryId(value);
    }
}