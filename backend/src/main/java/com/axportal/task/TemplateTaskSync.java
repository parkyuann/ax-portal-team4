package com.axportal.task;

import com.axportal.course.CourseAssigneeRepository;
import com.axportal.course.CourseRepository;
import com.axportal.course.domain.Course;
import com.axportal.course.domain.CourseAssignee;
import com.axportal.holiday.HolidayRepository;
import com.axportal.task.domain.Task;
import com.axportal.task.domain.TaskAssignee;
import com.axportal.task.schedule.DueDateCalculator;
import com.axportal.task.schedule.DueDateCalculator.Due;
import com.axportal.task.schedule.Holidays;
import com.axportal.template.domain.TaskTemplate;
import com.axportal.template.domain.TemplateBase;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 템플릿이 바뀐 뒤 그 템플릿으로 만든 할 일에 새 값을 맞춘다(운영 Q&A 23).
 *
 * 명세 TPL04는 "이후 등록하는 과정부터 반영"이라 적었으나 운영 Q&A가 우선이다.
 * 템플릿 수정(TPL04)과 가져오기(IMP06)가 같은 규칙을 쓰도록 한곳에 둔다.
 *
 * 미완료 할 일에는 이름, 영역, 검토 필요, 문서, offset을 맞춘다. 영역이 바뀌면
 * 담당자도 새 영역의 과정 담당자로 다시 채운다. offset이 바뀌면 기준일은 그대로 두고
 * 마감을 다시 계산한다.
 *
 * 완료된 할 일은 건드리지 않고, 템플릿과 달라진 건수만 센다.
 *
 * 기준 종류(base)가 시작일 기준과 종료일 기준 사이에서 바뀌면 새 기준일(과정 시작일
 * 또는 종료일)부터 마감을 다시 잡는다. 둘 다 과정당 할 일이 하나라 그대로 옮길 수 있다.
 * 월 주기나 상시 업무와 오가는 변경은 할 일을 만들거나 지워야 하고 완료 처리 방식도
 * 달라서 마감을 다시 계산하지 않는다. 이름 같은 나머지 값은 맞추고, 그렇게 두고 지나간
 * 건수만 센다.
 *
 * 보관한 과정의 할 일도 맞춘다. 보관을 풀었을 때 옛 값이 보이지 않게 하려는 것이다.
 *
 * 호출하는 쪽의 트랜잭션 안에서 돈다. 저장은 여기서 한다.
 */
@Component
@RequiredArgsConstructor
public class TemplateTaskSync {

    private final TaskRepository taskRepository;
    private final TaskAssigneeRepository taskAssigneeRepository;
    private final CourseAssigneeRepository courseAssigneeRepository;
    private final CourseRepository courseRepository;
    private final HolidayRepository holidayRepository;

    /**
     * @param updated                값이 바뀐 미완료 할 일 수
     * @param mismatchedDone         템플릿과 달라졌지만 완료라서 그대로 둔 할 일 수
     * @param skippedBaseTypeChange  기준 종류 변경을 옮길 수 없어 마감을 다시 계산하지 않은 미완료 할 일 수
     */
    public record Result(int updated, int mismatchedDone, int skippedBaseTypeChange) {
    }

    public Result apply(TaskTemplate template) {
        List<Task> tasks = taskRepository.findByTemplateId(template.getId());
        if (tasks.isEmpty()) {
            return new Result(0, 0, 0);
        }

        Set<Long> courseIds = tasks.stream()
                .map(Task::getCourseId)
                .collect(Collectors.toSet());
        Map<Long, Course> courses = courseRepository.findAllById(courseIds).stream()
                .collect(Collectors.toMap(Course::getId, course -> course));

        Set<Task> changed = new HashSet<>();
        List<Task> areaMoved = new ArrayList<>();
        Map<Task, Plan> reschedules = new LinkedHashMap<>();
        int mismatchedDone = 0;
        int skippedBaseTypeChange = 0;

        for (Task task : tasks) {
            int offset = template.offsetFor(courses.get(task.getCourseId()).isLongCourse());

            if (task.isDone()) {
                if (differs(task, template, offset)) {
                    mismatchedDone++;
                }
                continue;
            }

            boolean moved = !task.getAreaId().equals(template.getAreaId());
            if (task.applyTemplate(template.getName(), template.getAreaId(),
                    template.isNeedsReview(), template.getDocumentId())) {
                changed.add(task);
                if (moved) {
                    areaMoved.add(task);
                }
            }

            if (task.getBaseType() == template.getBaseType()) {
                if (task.hasDueDate() && task.getOffsetDays() != offset) {
                    reschedules.put(task,
                            new Plan(task.getBaseType(), task.getBaseDate(), offset));
                }
            } else if (isStartOrEnd(task.getBaseType()) && isStartOrEnd(template.getBaseType())) {
                Course course = courses.get(task.getCourseId());
                LocalDate baseDate = template.getBaseType() == TemplateBase.START
                        ? course.getStartDate()
                        : course.getEndDate();
                reschedules.put(task, new Plan(template.getBaseType(), baseDate, offset));
            } else {
                skippedBaseTypeChange++;
            }
        }

        reschedule(reschedules);
        changed.addAll(reschedules.keySet());

        if (!areaMoved.isEmpty()) {
            reassign(areaMoved, courseIds);
        }
        taskRepository.saveAll(changed);

        return new Result(changed.size(), mismatchedDone, skippedBaseTypeChange);
    }

    /** 마감을 다시 잡을 계획. 기준 종류가 바뀌면 기준일도 새로 잡는다. */
    private record Plan(TemplateBase baseType, LocalDate baseDate, int offset) {
    }

    private static boolean isStartOrEnd(TemplateBase base) {
        return base == TemplateBase.START || base == TemplateBase.END;
    }

    /** 완료된 할 일이 템플릿과 다른지 본다. 마감은 기준 종류가 같을 때만 비교한다. */
    private static boolean differs(Task task, TaskTemplate template, int offset) {
        if (!task.getTitle().equals(template.getName())
                || !task.getAreaId().equals(template.getAreaId())
                || task.isNeedsReview() != template.isNeedsReview()
                || !Objects.equals(task.getDocumentId(), template.getDocumentId())
                || task.getBaseType() != template.getBaseType()) {
            return true;
        }
        return task.hasDueDate() && task.getOffsetDays() != offset;
    }

    /**
     * 계획한 기준일과 offset으로 마감을 다시 잡는다. 기준 종류가 바뀌면 기준일도 새로 잡는다.
     *
     * 안 읽은 날짜를 Holidays는 "휴일 아님"으로 답한다. 새 원래 날짜의 최소·최대를
     * 잡고 당길 수 있는 상한만큼 앞을 더 읽는다.
     */
    private void reschedule(Map<Task, Plan> targets) {
        if (targets.isEmpty()) {
            return;
        }
        LocalDate from = null;
        LocalDate to = null;
        for (Plan plan : targets.values()) {
            LocalDate raw = plan.baseDate().plusDays(plan.offset());
            from = from == null || raw.isBefore(from) ? raw : from;
            to = to == null || raw.isAfter(to) ? raw : to;
        }
        Holidays holidays = Holidays.from(holidayRepository.findByDateBetween(
                from.minusDays(DueDateCalculator.MAX_SHIFT_DAYS), to));

        for (Map.Entry<Task, Plan> target : targets.entrySet()) {
            Task task = target.getKey();
            Plan plan = target.getValue();
            Due due = DueDateCalculator.compute(plan.baseDate(), plan.offset(), holidays);
            task.rebase(plan.baseType(), plan.baseDate(), plan.offset(), due);
        }
    }

    /** 영역이 바뀐 할 일의 담당자를 그 과정의 새 영역 담당자로 다시 채운다. */
    private void reassign(List<Task> moved, Set<Long> courseIds) {
        List<Long> taskIds = moved.stream().map(Task::getId).toList();
        taskAssigneeRepository.deleteByTaskIdIn(taskIds);
        taskAssigneeRepository.flush();

        Map<Long, List<CourseAssignee>> byCourse = courseAssigneeRepository
                .findByCourseIdIn(courseIds).stream()
                .collect(Collectors.groupingBy(CourseAssignee::getCourseId));

        List<TaskAssignee> rows = new ArrayList<>();
        for (Task task : moved) {
            for (CourseAssignee assignee : byCourse.getOrDefault(task.getCourseId(), List.of())) {
                if (assignee.getAreaId().equals(task.getAreaId())) {
                    rows.add(TaskAssignee.of(task.getId(), assignee.getUserId()));
                }
            }
        }
        taskAssigneeRepository.saveAll(rows);
    }
}
