package com.axportal.task;

import com.axportal.task.domain.Task;
import com.axportal.task.schedule.DueDateCalculator;
import com.axportal.task.schedule.DueDateCalculator.Due;
import com.axportal.task.schedule.Holidays;
import com.axportal.task.schedule.MonthlyCycleCalculator;
import com.axportal.task.schedule.MonthlyCycleCalculator.Cycle;
import com.axportal.template.domain.TaskTemplate;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 과정을 등록할 때 템플릿대로 할 일을 찍어낸다(명세 16절 생성).
 *
 * DB를 타지 않는다. 저장되지 않은 Task 목록을 돌려주고 저장은 부르는 쪽이 한다.
 * 배정(task_assignees)도 여기서 하지 않는다. 과정의 course_assignees를 할 일의
 * area_id로 찾아 채우는 일이라 저장하는 쪽이 맡는다.
 *
 * 템플릿별로 이렇게 갈린다.
 *   START      과정 시작일 기준 1개
 *   END        과정 종료일 기준 1개
 *   CYCLE_END  주기마다 1개. 기준일은 주기 종료일
 *   ALWAYS     1개. 마감 없음
 */
public final class TaskGenerator {

    private TaskGenerator() {
    }

    /**
     * 할 일을 찍을 과정 정보.
     *
     * @param longCourse 과정 길이. LONG이면 true다. 템플릿의 offsetLong·offsetShort를 고르는 데 쓴다
     */
    public record CourseSchedule(Long businessId, Long courseId,
                                 LocalDate startDate, LocalDate endDate,
                                 boolean longCourse) {
    }

    /** 휴일을 읽어 올 기간. */
    public record DateRange(LocalDate from, LocalDate to) {
    }

    public static List<Task> generate(CourseSchedule course, List<TaskTemplate> templates,
                                      Holidays holidays) {
        List<Task> tasks = new ArrayList<>();
        List<Cycle> cycles = null;

        for (TaskTemplate template : templates) {
            // 내려둔 템플릿으로는 새 할 일을 만들지 않는다. 이미 만든 할 일은 그대로 둔다
            if (!template.isActive()) {
                continue;
            }
            int offsetDays = template.offsetFor(course.longCourse());

            switch (template.getBaseType()) {
                case ALWAYS -> tasks.add(
                        Task.always(course.businessId(), course.courseId(), template));
                case START -> tasks.add(
                        scheduled(course, template, course.startDate(), offsetDays, holidays));
                case END -> tasks.add(
                        scheduled(course, template, course.endDate(), offsetDays, holidays));
                case CYCLE_END -> {
                    // 주기는 템플릿과 무관하게 과정 하나당 한 벌이라 처음 필요할 때만 센다
                    if (cycles == null) {
                        cycles = MonthlyCycleCalculator.cycles(course.startDate(), course.endDate());
                    }
                    for (Cycle cycle : cycles) {
                        Due due = DueDateCalculator.compute(cycle.end(), offsetDays, holidays);
                        tasks.add(Task.cyclic(course.businessId(), course.courseId(),
                                template, cycle, offsetDays, due));
                    }
                }
            }
        }
        return List.copyOf(tasks);
    }

    /**
     * 휴일을 한 번에 읽을 기간을 구한다. generate보다 먼저 부른다.
     *
     * 과정 기간만으로는 모자란다. START에 음수 offset이면 원래 날짜가 시작일보다
     * 앞이고, END에 양수 offset이면 종료일보다 뒤다. 거기서 연휴에 걸리면 더
     * 앞으로 간다.
     *
     * 안 읽은 날짜를 Holidays는 "휴일 아님"으로 답한다. 예외가 아니라 조용히
     * 틀린 마감이 나오므로, 당길 수 있는 상한(MAX_SHIFT_DAYS)만큼 앞을 더 읽는다.
     */
    public static DateRange holidayWindow(CourseSchedule course, List<TaskTemplate> templates) {
        LocalDate from = course.startDate();
        LocalDate to = course.endDate();

        List<Cycle> cycles = null;
        for (TaskTemplate template : templates) {
            if (!template.isActive()) {
                continue;
            }
            int offsetDays = template.offsetFor(course.longCourse());
            switch (template.getBaseType()) {
                case ALWAYS -> {
                    // 마감이 없어 읽을 날짜가 없다
                }
                case START -> {
                    LocalDate raw = course.startDate().plusDays(offsetDays);
                    from = min(from, raw);
                    to = max(to, raw);
                }
                case END -> {
                    LocalDate raw = course.endDate().plusDays(offsetDays);
                    from = min(from, raw);
                    to = max(to, raw);
                }
                case CYCLE_END -> {
                    if (cycles == null) {
                        cycles = MonthlyCycleCalculator.cycles(course.startDate(), course.endDate());
                    }
                    for (Cycle cycle : cycles) {
                        LocalDate raw = cycle.end().plusDays(offsetDays);
                        from = min(from, raw);
                        to = max(to, raw);
                    }
                }
            }
        }
        return new DateRange(from.minusDays(DueDateCalculator.MAX_SHIFT_DAYS), to);
    }

    private static Task scheduled(CourseSchedule course, TaskTemplate template,
                                  LocalDate baseDate, int offsetDays, Holidays holidays) {
        Due due = DueDateCalculator.compute(baseDate, offsetDays, holidays);
        return Task.scheduled(course.businessId(), course.courseId(),
                template, baseDate, offsetDays, due);
    }

    private static LocalDate min(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }

    private static LocalDate max(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }
}