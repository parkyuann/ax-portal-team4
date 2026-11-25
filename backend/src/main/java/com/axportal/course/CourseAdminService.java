package com.axportal.course;

import com.axportal.common.audit.AuditLog;
import com.axportal.common.audit.AuditLogRepository;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.AdminGuard;
import com.axportal.course.domain.Course;
import com.axportal.course.domain.CourseAssignee;
import com.axportal.course.domain.CourseLength;
import com.axportal.course.dto.CourseCreateResponse;
import com.axportal.course.dto.CoursePatchRequest;
import com.axportal.course.dto.CourseResponse;
import com.axportal.course.dto.CourseUpdateResponse;
import com.axportal.course.dto.CourseWriteRequest;
import com.axportal.holiday.HolidayRepository;
import com.axportal.lookup.AreaRepository;
import com.axportal.lookup.BusinessRepository;
import com.axportal.lookup.OrgUnitRepository;
import com.axportal.lookup.domain.Area;
import com.axportal.lookup.domain.Business;
import com.axportal.lookup.domain.OrgUnit;
import com.axportal.notification.NotificationService;
import com.axportal.task.TaskAssigneeRepository;
import com.axportal.task.TaskGenerator;
import com.axportal.task.TaskGenerator.CourseSchedule;
import com.axportal.task.TaskGenerator.DateRange;
import com.axportal.task.TaskRepository;
import com.axportal.task.TaskRescheduler;
import com.axportal.task.domain.Task;
import com.axportal.task.domain.TaskAssignee;
import com.axportal.task.schedule.Holidays;
import com.axportal.template.TaskTemplateRepository;
import com.axportal.template.domain.TaskTemplate;
import com.axportal.user.UserRepository;
import com.axportal.user.UserRoleRepository;
import com.axportal.user.domain.User;
import com.axportal.user.domain.UserRole;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CRS03 과정 등록. 관리자 전용이다.
 *
 * 과정을 만들고 그 사업의 활성 템플릿대로 할 일을 함께 찍는다. 명세 CRS03이
 * "과정·월 주기 할 일 생성은 한 트랜잭션"이라 중간에 실패하면 과정도 남지 않는다.
 *
 * 날짜 계산은 TaskGenerator와 그 아래 계산기들이 한다. 여기서는 입력을 검사하고
 * 저장하는 일만 맡는다.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CourseAdminService {

    private final CourseRepository courseRepository;
    private final CourseAssigneeRepository courseAssigneeRepository;
    private final TaskRepository taskRepository;
    private final TaskAssigneeRepository taskAssigneeRepository;
    private final TaskTemplateRepository templateRepository;
    private final HolidayRepository holidayRepository;
    private final BusinessRepository businessRepository;
    private final AreaRepository areaRepository;
    private final OrgUnitRepository orgUnitRepository;
    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final AuditLogRepository auditLogRepository;
    private final NotificationService notificationService;
    private final AdminGuard adminGuard;

    /** CRS03. */
    public CourseCreateResponse create(Long actorId, CourseWriteRequest request) {
        adminGuard.require(actorId);

        Long businessId = requireActiveBusiness(request.businessId());
        Long orgUnitId = requireOrgUnitOfBusiness(request.orgUnitId(), businessId);
        requirePeriod(request.startDate(), request.endDate());

        String externalKey = request.externalKey().trim();
        requireUniqueExternalKey(externalKey);

        Map<Long, List<Long>> assignees = resolveAssignees(request.assignees(), businessId);

        Course course = Course.create(businessId, externalKey, request.name().trim(),
                request.startDate(), request.endDate(), request.capacity(), orgUnitId);
        try {
            courseRepository.saveAndFlush(course);
        } catch (DataIntegrityViolationException e) {
            // 위 검사와 저장 사이에 같은 키가 들어온 경우다. 유일 제약이 막는다
            throw new ApiException(ErrorCode.EXTERNAL_KEY_EXISTS);
        }

        saveAssignees(course.getId(), assignees);
        notificationService.notifyAssigned(course, userIdsOf(assignees), actorId);
        int generatedTaskCount = generateTasks(course, assignees);

        audit("COURSE_CREATE", course.getBusinessId(), course.getId(), actorId);
        return new CourseCreateResponse(toResponse(course, assignees), generatedTaskCount);
    }

    /**
     * CRS04 수정. 보내지 않은 필드는 그대로 둔다.
     *
     * 시작일이나 종료일이 바뀌면 미완료 할 일의 마감만 다시 계산하고 완료 건은
     * 원 마감을 지킨다(명세 16절 일정 변경). 길이 구분(장기·단기)은 요청값이 아니라
 * 기간으로 서버가 정하고, 구분이 바뀌면 미완료 할 일은 새 구분의 offset으로 잡는다.
     */
    public CourseUpdateResponse update(Long actorId, String courseId, CoursePatchRequest request) {
        adminGuard.require(actorId);

        Course course = find(courseId);
        requireVersion(course.getVersion(), request.version());

        LocalDate startDate = request.startDate() == null ? course.getStartDate() : request.startDate();
        LocalDate endDate = request.endDate() == null ? course.getEndDate() : request.endDate();
        requirePeriod(startDate, endDate);
        // changeSchedule을 부르기 전에 비교해야 바뀌었는지 알 수 있다
        boolean scheduleChanged = !startDate.equals(course.getStartDate())
                || !endDate.equals(course.getEndDate());
        LocalDate previousStart = course.getStartDate();
        LocalDate previousEnd = course.getEndDate();
        CourseLength previousLength = course.getLengthType();

        if (request.name() != null) {
            course.rename(request.name().trim());
        }
        if (request.capacity() != null) {
            course.changeCapacity(request.capacity());
        }
        if (request.orgUnitId() != null) {
            course.changeOrgUnit(requireOrgUnitOfBusiness(request.orgUnitId(), course.getBusinessId()));
        }
        if (scheduleChanged) {
            course.changeSchedule(startDate, endDate);
        }

        Map<Long, List<Long>> assignees;
        if (request.assignees() == null) {
            assignees = currentAssignees(course.getId());
        } else {
            Set<Long> previous = userIdsOf(currentAssignees(course.getId()));
            assignees = resolveAssignees(request.assignees(), course.getBusinessId());
            replaceAssignees(course.getId(), assignees);
            // 새로 담당이 된 사람에게만 알린다. 기존 담당자에게 다시 알리지 않는다
            Set<Long> added = userIdsOf(assignees);
            added.removeAll(previous);
            notificationService.notifyAssigned(course, added, actorId);
        }

        TaskRescheduler.Result result = scheduleChanged
                ? recalculate(course, course.getLengthType() != previousLength)
                : new TaskRescheduler.Result(0, 0, 0);

        // 담당만 바뀌어도 courses 행을 건드려 낙관적 잠금이 걸리게 한다
        course.markUpdated();
        courseRepository.saveAndFlush(course);

        if (scheduleChanged) {
            // 명세 CRS04가 일정 변경에 변경 이력을 요구한다. 나중에 "이 할 일 마감이
            // 왜 바뀌었냐"는 물음에 답하려면 이전 값과 재계산 건수가 있어야 한다
            audit("COURSE_UPDATE", course.getBusinessId(), course.getId(), actorId, Map.of(
                    "startDateBefore", previousStart.toString(),
                    "startDateAfter", startDate.toString(),
                    "endDateBefore", previousEnd.toString(),
                    "endDateAfter", endDate.toString(),
                    "lengthBefore", previousLength.name(),
                    "lengthAfter", course.getLengthType().name(),
                    "recalculated", String.valueOf(result.recalculated()),
                    "preservedCompleted", String.valueOf(result.preservedCompleted())));
        } else {
            audit("COURSE_UPDATE", course.getBusinessId(), course.getId(), actorId);
        }
        return new CourseUpdateResponse(toResponse(course, assignees),
                result.recalculated(), result.preservedCompleted());
    }

    /**
     * 기간이 바뀐 과정의 미완료 할 일 마감을 다시 잡는다.
     * 길이 구분이 바뀌었으면 offset도 새 구분 것으로 다시 고른다.
     */
    private TaskRescheduler.Result recalculate(Course course, boolean lengthChanged) {
        List<Task> tasks = taskRepository.findByCourseId(course.getId());
        if (tasks.isEmpty()) {
            return new TaskRescheduler.Result(0, 0, 0);
        }

        CourseSchedule schedule = new CourseSchedule(course.getBusinessId(), course.getId(),
                course.getStartDate(), course.getEndDate(), course.isLongCourse());

        ToIntFunction<Task> offsetOf = lengthChanged
                ? offsetsOfNewLength(tasks, course) : Task::getOffsetDays;

        DateRange window = TaskRescheduler.holidayWindow(tasks, schedule, offsetOf);
        Holidays holidays = Holidays.from(
                holidayRepository.findByDateBetween(window.from(), window.to()));

        TaskRescheduler.Result result = TaskRescheduler.forSchedule(tasks, schedule, holidays, offsetOf);
        taskRepository.saveAll(tasks);
        return result;
    }

    /** 할 일의 템플릿에서 새 길이 구분의 offset을 꺼낸다. 템플릿을 못 찾으면 기존 값을 쓴다. */
    private ToIntFunction<Task> offsetsOfNewLength(List<Task> tasks, Course course) {
        Set<Long> templateIds = tasks.stream()
                .map(Task::getTemplateId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, TaskTemplate> templates = new HashMap<>();
        templateRepository.findAllById(templateIds)
                .forEach(template -> templates.put(template.getId(), template));
        return task -> {
            TaskTemplate template = templates.get(task.getTemplateId());
            return template == null
                    ? task.getOffsetDays() : template.offsetFor(course.isLongCourse());
        };
    }

    /**
     * 배정을 통째로 갈아 끼운다(명세 CoursePatch "전체 영역 배정 스냅샷 교체").
     *
     * 이미 만들어진 할 일의 담당자는 미완료 건만 따라 바꾸고 완료 건은 그대로 둔다.
     * 명세 17절이 "과정 담당자 변경이 기존 할 일의 담당자에게 반영되는 범위와 완료
     * 기록 보존 정책은 미확정"으로 두고 있어, 같은 문서가 정해 둔 일정 변경 규칙
     * (미완료만 반영, 완료 유지)에 맞췄다. 운영 측 확인이 필요한 자리다.
     */
    private void replaceAssignees(Long courseId, Map<Long, List<Long>> assignees) {
        courseAssigneeRepository.deleteByCourseId(courseId);
        courseAssigneeRepository.flush();
        saveAssignees(courseId, assignees);

        List<Task> pending = taskRepository.findByCourseId(courseId).stream()
                .filter(task -> !task.isDone())
                .toList();
        if (pending.isEmpty()) {
            return;
        }

        List<Long> taskIds = pending.stream().map(Task::getId).toList();
        taskAssigneeRepository.deleteByTaskIdIn(taskIds);
        taskAssigneeRepository.flush();

        List<TaskAssignee> rows = new ArrayList<>();
        for (Task task : pending) {
            for (Long userId : assignees.getOrDefault(task.getAreaId(), List.of())) {
                rows.add(TaskAssignee.of(task.getId(), userId));
            }
        }
        taskAssigneeRepository.saveAll(rows);
    }

    private static Set<Long> userIdsOf(Map<Long, List<Long>> assignees) {
        Set<Long> ids = new LinkedHashSet<>();
        assignees.values().forEach(ids::addAll);
        return ids;
    }

    private Map<Long, List<Long>> currentAssignees(Long courseId) {
        Map<Long, List<Long>> byArea = new LinkedHashMap<>();
        for (CourseAssignee row : courseAssigneeRepository.findByCourseId(courseId)) {
            byArea.computeIfAbsent(row.getAreaId(), key -> new ArrayList<>()).add(row.getUserId());
        }
        return byArea;
    }

    private Course find(String courseId) {
        return courseRepository.findById(pathId(courseId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }

    private void requireVersion(int current, int requested) {
        if (current != requested) {
            throw new ApiException(ErrorCode.VERSION_CONFLICT);
        }
    }

    /**
     * 그 사업의 활성 템플릿대로 할 일을 찍는다.
     *
     * 쉬는 날은 과정 기간 밖까지 걸린다. START에 음수 offset이면 원래 날짜가
     * 시작일보다 앞이고, END에 양수 offset이면 종료일보다 뒤다. 그래서 필요한
     * 기간을 먼저 구해 한 번에 읽는다. 날짜마다 DB를 때리면 과정 하나에 수백 번이 된다.
     */
    private int generateTasks(Course course, Map<Long, List<Long>> assignees) {
        List<TaskTemplate> templates = templateRepository
                .findByBusinessIdAndActiveTrueOrderByStageAscIdAsc(course.getBusinessId());
        if (templates.isEmpty()) {
            return 0;
        }

        CourseSchedule schedule = new CourseSchedule(course.getBusinessId(), course.getId(),
                course.getStartDate(), course.getEndDate(), course.isLongCourse());

        DateRange window = TaskGenerator.holidayWindow(schedule, templates);
        Holidays holidays = Holidays.from(
                holidayRepository.findByDateBetween(window.from(), window.to()));

        List<Task> tasks = TaskGenerator.generate(schedule, templates, holidays);
        taskRepository.saveAll(tasks);
        // id가 있어야 task_assignees를 넣을 수 있다
        taskRepository.flush();

        List<TaskAssignee> rows = new ArrayList<>();
        for (Task task : tasks) {
            for (Long userId : assignees.getOrDefault(task.getAreaId(), List.of())) {
                rows.add(TaskAssignee.of(task.getId(), userId));
            }
        }
        taskAssigneeRepository.saveAll(rows);

        return tasks.size();
    }

    private void saveAssignees(Long courseId, Map<Long, List<Long>> assignees) {
        List<CourseAssignee> rows = new ArrayList<>();
        assignees.forEach((areaId, userIds) -> userIds
                .forEach(userId -> rows.add(CourseAssignee.of(courseId, areaId, userId))));
        courseAssigneeRepository.saveAll(rows);
    }

    /**
     * 영역별 담당자를 영역 id로 묶는다.
     * 한 요청에 같은 영역이 두 번 오면 422다(명세 CoursePatch "한 배열 내 areaId 중복422").
     */
    private Map<Long, List<Long>> resolveAssignees(List<CourseWriteRequest.AssigneeGroup> groups,
                                                   Long businessId) {
        Map<Long, List<Long>> byArea = new LinkedHashMap<>();
        for (CourseWriteRequest.AssigneeGroup group : groups) {
            Long areaId = requireAreaOfBusiness(group.areaId(), businessId);
            if (byArea.containsKey(areaId)) {
                throw invalid("assignees", "DUPLICATE", "같은 영역이 두 번 들어왔습니다.");
            }
            byArea.put(areaId, requireActiveUsers(group.userIds(), businessId));
        }
        return byArea;
    }

    /**
     * 배정할 사람이 있고 활성이며 이 사업 사람인지 본다
     * (명세 15절 "입력 user는 활성·허용 범위 검사").
     *
     * 공동 담당은 허용하되 같은 사람이 두 번 들어오면 한 번만 둔다. 복합 기본키가
     * 겹쳐 저장이 깨진다.
     *
     * 남의 사업 사용자를 배정하면 그 사람은 사업 컨텍스트가 달라 그 할 일을 보지도
     * 처리하지도 못한다. 아무도 끝낼 수 없는 할 일이 남으므로 전원을 검사한다.
     */
    private List<Long> requireActiveUsers(List<String> userIds, Long businessId) {
        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        for (String raw : userIds) {
            ids.add(bodyId(raw, "assignees"));
        }
        if (ids.isEmpty()) {
            // 담당 누락은 빈 배열이다(명세 15절). 나중에 배정할 수 있다
            return List.of();
        }

        List<User> found = userRepository.findAllById(ids);
        if (found.size() != ids.size()) {
            throw invalid("assignees", "NOT_FOUND", "담당자를 찾을 수 없습니다.");
        }
        Set<Long> reachable = reachBusiness(found, businessId);
        for (User user : found) {
            if (!user.isActive()) {
                throw invalid("assignees", "INACTIVE", "활성 사용자만 배정할 수 있습니다.");
            }
            if (!reachable.contains(user.getId())) {
                throw invalid("assignees", "BUSINESS_MISMATCH", "이 사업의 사용자가 아닙니다.");
            }
        }
        return List.copyOf(ids);
    }

    /**
     * 그 사업에 닿는 사람만 고른다. 길이 둘이다.
     *   소속 조직(users.org_unit_id)이 그 사업에 속한다
     *   그 사업의 역할을 가졌다. GLOBAL 역할은 모든 사업에 닿는다
     *
     * 소속만 보면 관리자가 걸린다. 관리자는 특정 조직에 매이지 않아 소속이 비어 있고
     * (USR04, 픽스처와 시드도 비워 둔다) GLOBAL 역할로 모든 사업을 본다. 반대로 역할만
     * 보면 역할 없이 소속만 있는 사람이 걸린다. 그래서 둘을 합집합으로 본다.
     *
     * 소속도 역할도 없으면 어느 사업에도 닿지 않는다. 배정해도 그 할 일을 못 보므로
     * 여기서 빠진다.
     *
     * 역할의 사업은 user_roles의 범위를 거쳐 나온다. RoleRanker와 CourseScopeResolver가
     * 쓰는 쿼리를 그대로 써서 판정 기준이 갈리지 않게 한다.
     *
     * 사람마다 읽지 않도록 쿼리 세 번으로 끝낸다. 배정 인원이 늘어도 늘지 않는다.
     */
    public Set<Long> reachBusiness(List<User> users, Long businessId) {
        Set<Long> reachable = new HashSet<>();

        List<Long> orgUnitIds = users.stream()
                .map(User::getOrgUnitId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (!orgUnitIds.isEmpty()) {
            Set<Long> ofBusiness = new HashSet<>();
            for (OrgUnit orgUnit : orgUnitRepository.findAllById(orgUnitIds)) {
                if (orgUnit.getBusinessId().equals(businessId)) {
                    ofBusiness.add(orgUnit.getId());
                }
            }
            for (User user : users) {
                if (ofBusiness.contains(user.getOrgUnitId())) {
                    reachable.add(user.getId());
                }
            }
        }

        List<Long> userIds = users.stream().map(User::getId).toList();
        Map<Long, Long> businessByRole = new HashMap<>();
        for (UserRoleRepository.RoleBusiness row
                : userRoleRepository.findRoleBusinessIdsByUserIdIn(userIds)) {
            businessByRole.put(row.getRoleId(), row.getBusinessId());
        }
        for (UserRole role : userRoleRepository.findByUserIdIn(userIds)) {
            Long roleBusinessId = businessByRole.get(role.getId());
            // GLOBAL 역할은 businessId가 null이라 모든 사업에서 쓴다
            if (roleBusinessId == null || roleBusinessId.equals(businessId)) {
                reachable.add(role.getUserId());
            }
        }
        return reachable;
    }

    private Long requireActiveBusiness(String businessId) {
        Long id = bodyId(businessId, "businessId");
        businessRepository.findById(id)
                .filter(Business::isActive)
                .orElseThrow(() -> invalid("businessId", "NOT_FOUND", "사업을 찾을 수 없습니다."));
        return id;
    }

    /** 조직 단위가 그 사업의 것이고 쓸 수 있는 상태인지 본다. */
    private Long requireOrgUnitOfBusiness(String orgUnitId, Long businessId) {
        Long id = bodyId(orgUnitId, "orgUnitId");
        OrgUnit orgUnit = orgUnitRepository.findById(id)
                .orElseThrow(() -> invalid("orgUnitId", "NOT_FOUND", "조직 단위를 찾을 수 없습니다."));
        if (!orgUnit.getBusinessId().equals(businessId)) {
            throw invalid("orgUnitId", "BUSINESS_MISMATCH", "이 사업의 조직 단위가 아닙니다.");
        }
        if (!orgUnit.isActive()) {
            throw invalid("orgUnitId", "INACTIVE", "사용하지 않는 조직 단위입니다.");
        }
        // 폐쇄 조직은 운영이 끝나 기록 열람용으로 남긴 곳이다. 그 조직의 과정은
        // 담당자에게 보이지 않으므로(운영 측 답변 2026-10-30 3번) 만들어도 아무도
        // 처리할 수 없다. 과정을 그 조직으로 옮기는 것도 같은 이유로 막는다
        if (orgUnit.isPublic()) {
            throw invalid("orgUnitId", "CLOSED", "운영이 끝난 조직 단위입니다.");
        }
        return id;
    }

    /**
     * 영역이 그 사업의 것이고 쓸 수 있는 상태인지 본다.
     * 남의 사업 영역에 배정하면 그 영역의 할 일이 엉뚱한 사람에게 간다.
     */
    private Long requireAreaOfBusiness(String areaId, Long businessId) {
        Long id = bodyId(areaId, "assignees");
        Area area = areaRepository.findById(id)
                .orElseThrow(() -> invalid("assignees", "NOT_FOUND", "영역을 찾을 수 없습니다."));
        if (!area.getBusinessId().equals(businessId)) {
            throw invalid("assignees", "BUSINESS_MISMATCH", "이 사업의 영역이 아닙니다.");
        }
        if (!area.isActive()) {
            throw invalid("assignees", "INACTIVE", "사용하지 않는 영역입니다.");
        }
        return id;
    }

    private void requirePeriod(LocalDate startDate, LocalDate endDate) {
        if (startDate.isAfter(endDate)) {
            throw invalid("endDate", "INVALID", "종료일이 시작일보다 빠릅니다.");
        }
    }

    /**
     * 외부 키 중복을 저장 전에 본다.
     * DB가 잡게 두면 담당자 FK 위반과 구분할 수 없어, 먼저 걸러 둔다.
     */
    private void requireUniqueExternalKey(String externalKey) {
        if (courseRepository.existsByExternalKey(externalKey)) {
            throw new ApiException(ErrorCode.EXTERNAL_KEY_EXISTS);
        }
    }

    private CourseResponse toResponse(Course course, Map<Long, List<Long>> assignees) {
        List<CourseResponse.AssigneeGroup> groups = new ArrayList<>();
        assignees.forEach((areaId, userIds) -> groups.add(new CourseResponse.AssigneeGroup(
                String.valueOf(areaId),
                userIds.stream().map(String::valueOf).toList())));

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

    private void audit(String action, Long businessId, Long targetId, Long actorId) {
        auditLogRepository.save(
                AuditLog.of(businessId, action, "COURSE", String.valueOf(targetId), actorId));
    }

    /** 일정 변경처럼 무엇이 어떻게 바뀌었는지 남겨야 하는 경우에 쓴다. */
    private void audit(String action, Long businessId, Long targetId, Long actorId,
                       Map<String, String> changes) {
        auditLogRepository.save(
                AuditLog.of(businessId, action, "COURSE", String.valueOf(targetId), actorId, changes));
    }

    /** 경로 변수는 400이다(명세 1.3). */
    private Long pathId(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }

    /** 요청 본문의 id는 422다(명세 1.3). */
    private Long bodyId(String value, String field) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException | NullPointerException e) {
            throw invalid(field, "INVALID", "형식을 확인해 주세요.");
        }
    }

    private ApiException invalid(String field, String code, String message) {
        return new ApiException(ErrorCode.VALIDATION_ERROR,
                List.of(new ApiException.FieldError(field, code, message)));
    }
}