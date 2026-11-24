package com.axportal.task;

import com.axportal.task.TaskGenerator.CourseSchedule;
import com.axportal.task.TaskGenerator.DateRange;
import com.axportal.task.domain.Task;
import com.axportal.task.schedule.DueDateCalculator;
import com.axportal.task.schedule.DueDateCalculator.Due;
import com.axportal.task.schedule.Holidays;
import com.axportal.task.schedule.MonthlyCycleCalculator;
import com.axportal.task.schedule.MonthlyCycleCalculator.Cycle;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.function.ToIntFunction;

/**
 * 이미 만든 할 일의 마감을 다시 잡는다.
 *
 * 부르는 쪽이 둘이다.
 *   CRS04 과정 기간 변경   기준일이 바뀐다
 *   공휴일 추가·삭제·갱신  기준일은 그대로고 당긴 결과만 바뀐다(#36)
 *
 * 어느 할 일을 넘길지는 부르는 쪽이 고른다. 과정 쪽은 그 과정의 할 일을, 공휴일
 * 쪽은 바뀐 날짜에 걸리는 할 일을 넘긴다. 여기에 과정이나 공휴일 서비스를 끌어다
 * 쓰지 않는 건 둘 다 이 엔진을 부르게 하기 위해서다.
 *
 * 공통 규칙은 둘이다. 완료된 할 일은 건드리지 않고(명세 16절 "완료 건 유지"),
 * 마감 없는 상시 업무는 대상이 아니다.
 */
public final class TaskRescheduler {

    private TaskRescheduler() {
    }

    /**
     * @param recalculated       다시 계산한 건수. 미완료이고 마감이 있는 할 일이다
     * @param changed            그중 실제로 마감이 바뀐 건수
     * @param preservedCompleted 완료라서 그대로 둔 건수
     */
    public record Result(int recalculated, int changed, int preservedCompleted) {
    }

    /**
     * 쉬는 날이 바뀌었다. 기준일과 offset은 그대로 두고 원래 날짜에서 다시 당긴다.
     *
     * 휴무일을 지우면 그날이 영업일로 돌아오므로 마감이 뒤로 밀리기도 한다.
     * raw_date를 저장해 두는 이유가 이것이다. due_date만 있으면 되돌릴 기준이 없다.
     */
    public static Result forHolidays(Collection<Task> tasks, Holidays holidays) {
        int recalculated = 0;
        int changed = 0;
        int preserved = 0;

        for (Task task : tasks) {
            if (task.isDone()) {
                preserved++;
                continue;
            }
            if (!task.hasDueDate()) {
                continue;
            }
            recalculated++;
            // offset 0으로 부르면 raw_date가 그대로 원래 날짜가 된다
            Due due = DueDateCalculator.compute(task.getRawDate(), 0, holidays);
            if (due.dueDate().equals(task.getDueDate())) {
                continue;
            }
            task.reschedule(task.getBaseDate(), task.getOffsetDays(), due);
            changed++;
        }
        return new Result(recalculated, changed, preserved);
    }

    /**
     * 과정 기간이 바뀌었다. 기준일부터 다시 잡는다.
     *
     * offset은 기본적으로 다시 고르지 않는다. 명세 16절의 일정 변경은 시작일과
     * 종료일이 바뀐 경우를 말하고, offset은 생성 시점 값을 쓰며 최신 템플릿 값으로
     * 덮어쓰지 않는다(명세 15절 Task). 다만 기간이 바뀌어 길이 구분(LONG·SHORT)이
     * 달라지면 부르는 쪽이 offsetOf로 새 구분의 offset을 넘긴다(운영 측 질의응답 42번).
     *
     * 주기가 늘거나 줄면 할 일을 만들거나 지우지 않는다. 기간이 줄어 사라진 주기의
     * 할 일은 그대로 두고, 늘어난 주기의 할 일은 만들지 않는다. 명세 17절이 "과정
     * 기간 축소·재확장 시 미완료 주기의 비활성·복원 방식은 미확정"으로 두고 있어,
     * 정해지기 전까지 기록을 건드리지 않는 쪽을 고른다.
     */
    public static Result forSchedule(Collection<Task> tasks, CourseSchedule schedule,
                                     Holidays holidays) {
        return forSchedule(tasks, schedule, holidays, Task::getOffsetDays);
    }

    /** offsetOf가 할 일마다 쓸 offset을 정한다. */
    public static Result forSchedule(Collection<Task> tasks, CourseSchedule schedule,
                                     Holidays holidays, ToIntFunction<Task> offsetOf) {
        Map<Integer, Cycle> cycles = cyclesByNo(schedule);

        int recalculated = 0;
        int changed = 0;
        int preserved = 0;

        for (Task task : tasks) {
            if (task.isDone()) {
                preserved++;
                continue;
            }
            if (!task.hasDueDate()) {
                continue;
            }
            LocalDate baseDate = newBaseDate(task, schedule, cycles);
            if (baseDate == null) {
                continue;
            }
            recalculated++;

            int offset = offsetOf.applyAsInt(task);
            Due due = DueDateCalculator.compute(baseDate, offset, holidays);
            if (due.dueDate().equals(task.getDueDate())
                    && baseDate.equals(task.getBaseDate())
                    && offset == task.getOffsetDays()) {
                continue;
            }
            task.reschedule(baseDate, offset, due);
            changed++;
        }
        return new Result(recalculated, changed, preserved);
    }

    /**
     * forSchedule에 넘길 휴일을 읽어 올 기간. forSchedule보다 먼저 부른다.
     *
     * 새 기준일에 offset을 더한 날짜들이 과정 기간 밖으로 나갈 수 있어, 그 최소·최대를
     * 잡고 당길 수 있는 상한만큼 앞을 더 읽는다. 안 읽은 날짜를 Holidays는 "휴일 아님"으로
     * 답하므로, 모자라면 예외가 아니라 조용히 틀린 마감이 나온다.
     */
    public static DateRange holidayWindow(Collection<Task> tasks, CourseSchedule schedule) {
        return holidayWindow(tasks, schedule, Task::getOffsetDays);
    }

    /** forSchedule에 같은 offsetOf를 넘기는 경우에 쓴다. */
    public static DateRange holidayWindow(Collection<Task> tasks, CourseSchedule schedule,
                                          ToIntFunction<Task> offsetOf) {
        Map<Integer, Cycle> cycles = cyclesByNo(schedule);

        LocalDate from = schedule.startDate();
        LocalDate to = schedule.endDate();
        for (Task task : tasks) {
            if (task.isDone() || !task.hasDueDate()) {
                continue;
            }
            LocalDate baseDate = newBaseDate(task, schedule, cycles);
            if (baseDate == null) {
                continue;
            }
            LocalDate rawDate = baseDate.plusDays(offsetOf.applyAsInt(task));
            if (rawDate.isBefore(from)) {
                from = rawDate;
            }
            if (rawDate.isAfter(to)) {
                to = rawDate;
            }
        }
        return new DateRange(from.minusDays(DueDateCalculator.MAX_SHIFT_DAYS), to);
    }

    /** 대상이 아니면 null이다. */
    private static LocalDate newBaseDate(Task task, CourseSchedule schedule,
                                         Map<Integer, Cycle> cycles) {
        return switch (task.getBaseType()) {
            case START -> schedule.startDate();
            case END -> schedule.endDate();
            case CYCLE_END -> {
                Cycle cycle = cycles.get(task.getCycleNo());
                // 기간이 줄어 이 주기가 없어졌다. 할 일은 그대로 둔다
                yield cycle == null ? null : cycle.end();
            }
            // 마감이 없어 위에서 이미 걸러진다
            case ALWAYS -> null;
        };
    }

    private static Map<Integer, Cycle> cyclesByNo(CourseSchedule schedule) {
        Map<Integer, Cycle> byNo = new HashMap<>();
        for (Cycle cycle : MonthlyCycleCalculator.cycles(schedule.startDate(), schedule.endDate())) {
            byNo.put(cycle.cycleNo(), cycle);
        }
        return byNo;
    }
}