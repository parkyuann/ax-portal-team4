package com.axportal.task;

import static org.assertj.core.api.Assertions.assertThat;

import com.axportal.holiday.Holiday;
import com.axportal.task.TaskGenerator.CourseSchedule;
import com.axportal.task.TaskRescheduler.Result;
import com.axportal.task.domain.Task;
import com.axportal.task.schedule.Holidays;
import com.axportal.template.domain.TaskTemplate;
import com.axportal.template.domain.TemplateBase;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 마감 재계산. DB를 타지 않는 순수 계산이라 스프링 없이 돌린다.
 *
 * 쓰는 과정은 2026-03-02(월) ~ 2026-06-30(화)이다. 주기는 넷으로 나뉜다.
 *   1  03-02 ~ 04-01   2  04-02 ~ 05-01   3  05-02 ~ 06-01   4  06-02 ~ 06-30
 */
class TaskReschedulerTest {

    private static final Long BUSINESS_ID = 1L;
    private static final Long COURSE_ID = 10L;
    private static final Long ACTOR_ID = 99L;

    private static LocalDate d(String iso) {
        return LocalDate.parse(iso);
    }

    private static CourseSchedule course(String start, String end) {
        return new CourseSchedule(BUSINESS_ID, COURSE_ID, d(start), d(end), true);
    }

    private static TaskTemplate template(TemplateBase base, int offset) {
        return TaskTemplate.create(BUSINESS_ID, "TPL-A", "예시 할 일", "정산", 7L,
                List.of(), base, offset, null, null, null, null, null, false, true);
    }

    /** 템플릿 하나로 과정 할 일을 만든다. */
    private static List<Task> tasksOf(CourseSchedule schedule, TemplateBase base, int offset,
                                      Holidays holidays) {
        return TaskGenerator.generate(schedule, List.of(template(base, offset)), holidays);
    }

    private static Holidays holidays(String... isoDates) {
        return Holidays.from(List.of(isoDates).stream()
                .map(iso -> new Holiday(d(iso), "예시 휴일", Holiday.Source.API))
                .toList());
    }

    // =====================================================
    // 쉬는 날이 바뀐 경우
    // =====================================================

    @Test
    @DisplayName("공휴일이 생기면 마감을 당긴다")
    void 휴일이_생기면_당긴다() {
        // 03-02 월 + 3일 = 03-05 목. 처음에는 쉬는 날이 없어 그대로다
        Task task = tasksOf(course("2026-03-02", "2026-06-30"),
                TemplateBase.START, 3, Holidays.none()).get(0);
        assertThat(task.getDueDate()).isEqualTo(d("2026-03-05"));

        Result result = TaskRescheduler.forHolidays(List.of(task), holidays("2026-03-05"));

        assertThat(task.getDueDate()).isEqualTo(d("2026-03-04"));
        // 원래 날짜는 그대로 둔다
        assertThat(task.getRawDate()).isEqualTo(d("2026-03-05"));
        assertThat(task.getShiftReasons()).containsExactly("PUBLIC_HOLIDAY");
        assertThat(result.recalculated()).isEqualTo(1);
        assertThat(result.changed()).isEqualTo(1);
    }

    @Test
    @DisplayName("휴일이 사라지면 마감이 원래 날짜로 돌아간다")
    void 휴일이_사라지면_되돌린다() {
        // 관리자가 회사 휴무일을 잘못 넣었다가 지운 경우다
        Task task = tasksOf(course("2026-03-02", "2026-06-30"),
                TemplateBase.START, 3, holidays("2026-03-05")).get(0);
        assertThat(task.getDueDate()).isEqualTo(d("2026-03-04"));

        Result result = TaskRescheduler.forHolidays(List.of(task), Holidays.none());

        assertThat(task.getDueDate()).isEqualTo(d("2026-03-05"));
        assertThat(task.getShiftReasons()).isEmpty();
        assertThat(result.changed()).isEqualTo(1);
    }

    @Test
    @DisplayName("마감이 그대로면 건드리지 않는다")
    void 안_바뀌면_그대로_둔다() {
        Task task = tasksOf(course("2026-03-02", "2026-06-30"),
                TemplateBase.START, 3, Holidays.none()).get(0);

        // 할 일과 상관없는 날을 휴일로 넣는다
        Result result = TaskRescheduler.forHolidays(List.of(task), holidays("2026-04-15"));

        assertThat(task.getDueDate()).isEqualTo(d("2026-03-05"));
        assertThat(result.recalculated()).isEqualTo(1);
        assertThat(result.changed()).isZero();
    }

    @Test
    @DisplayName("완료된 할 일은 건드리지 않는다")
    void 완료_건은_유지한다() {
        Task task = tasksOf(course("2026-03-02", "2026-06-30"),
                TemplateBase.START, 3, Holidays.none()).get(0);
        task.complete(ACTOR_ID);

        Result result = TaskRescheduler.forHolidays(List.of(task), holidays("2026-03-05"));

        assertThat(task.getDueDate()).isEqualTo(d("2026-03-05"));
        assertThat(result.preservedCompleted()).isEqualTo(1);
        assertThat(result.recalculated()).isZero();
    }

    @Test
    @DisplayName("마감 없는 상시 업무는 대상이 아니다")
    void 상시_업무는_건너뛴다() {
        Task task = tasksOf(course("2026-03-02", "2026-06-30"),
                TemplateBase.ALWAYS, 3, Holidays.none()).get(0);

        Result result = TaskRescheduler.forHolidays(List.of(task), holidays("2026-03-05"));

        assertThat(task.getDueDate()).isNull();
        assertThat(result.recalculated()).isZero();
        assertThat(result.changed()).isZero();
    }

    // =====================================================
    // 과정 기간이 바뀐 경우
    // =====================================================

    @Test
    @DisplayName("종료일이 바뀌면 END 할 일이 따라간다")
    void 종료일_변경을_따라간다() {
        CourseSchedule before = course("2026-03-02", "2026-06-30");
        Task task = tasksOf(before, TemplateBase.END, 10, Holidays.none()).get(0);
        // 06-30 화 + 10일 = 07-10 금
        assertThat(task.getDueDate()).isEqualTo(d("2026-07-10"));

        CourseSchedule after = course("2026-03-02", "2026-07-31");
        Result result = TaskRescheduler.forSchedule(List.of(task), after, Holidays.none());

        // 07-31 금 + 10일 = 08-10 월
        assertThat(task.getBaseDate()).isEqualTo(d("2026-07-31"));
        assertThat(task.getRawDate()).isEqualTo(d("2026-08-10"));
        assertThat(task.getDueDate()).isEqualTo(d("2026-08-10"));
        assertThat(result.changed()).isEqualTo(1);
    }

    @Test
    @DisplayName("시작일이 바뀌면 START 할 일이 따라간다")
    void 시작일_변경을_따라간다() {
        CourseSchedule before = course("2026-03-02", "2026-06-30");
        Task task = tasksOf(before, TemplateBase.START, 3, Holidays.none()).get(0);

        CourseSchedule after = course("2026-03-09", "2026-06-30");
        TaskRescheduler.forSchedule(List.of(task), after, Holidays.none());

        // 03-09 월 + 3일 = 03-12 목
        assertThat(task.getBaseDate()).isEqualTo(d("2026-03-09"));
        assertThat(task.getDueDate()).isEqualTo(d("2026-03-12"));
    }

    @Test
    @DisplayName("주기 할 일은 같은 번호의 새 주기 종료일을 쓴다")
    void 주기_할_일은_번호로_찾는다() {
        CourseSchedule before = course("2026-03-02", "2026-06-30");
        List<Task> tasks = tasksOf(before, TemplateBase.CYCLE_END, 0, Holidays.none());
        assertThat(tasks).hasSize(4);
        assertThat(tasks.get(3).getBaseDate()).isEqualTo(d("2026-06-30"));

        // 종료일을 늘리면 4주기의 끝이 06-30에서 07-01로 바뀐다
        CourseSchedule after = course("2026-03-02", "2026-07-15");
        TaskRescheduler.forSchedule(tasks, after, Holidays.none());

        assertThat(tasks.get(0).getBaseDate()).isEqualTo(d("2026-04-01"));
        assertThat(tasks.get(3).getBaseDate()).isEqualTo(d("2026-07-01"));
    }

    @Test
    @DisplayName("기간이 줄어 사라진 주기의 할 일은 건드리지 않는다")
    void 사라진_주기는_그대로_둔다() {
        CourseSchedule before = course("2026-03-02", "2026-06-30");
        List<Task> tasks = tasksOf(before, TemplateBase.CYCLE_END, 0, Holidays.none());
        Task fourth = tasks.get(3);
        LocalDate dueBefore = fourth.getDueDate();

        // 종료일을 04-30으로 줄이면 주기가 둘만 남는다
        CourseSchedule after = course("2026-03-02", "2026-04-30");
        Result result = TaskRescheduler.forSchedule(tasks, after, Holidays.none());

        assertThat(fourth.getDueDate()).isEqualTo(dueBefore);
        // 1·2주기만 대상이 된다
        assertThat(result.recalculated()).isEqualTo(2);
    }

    @Test
    @DisplayName("기간이 바뀌어도 완료 건은 그대로다")
    void 기간이_바뀌어도_완료_건은_유지한다() {
        CourseSchedule before = course("2026-03-02", "2026-06-30");
        Task task = tasksOf(before, TemplateBase.END, 10, Holidays.none()).get(0);
        task.complete(ACTOR_ID);

        CourseSchedule after = course("2026-03-02", "2026-07-31");
        Result result = TaskRescheduler.forSchedule(List.of(task), after, Holidays.none());

        assertThat(task.getDueDate()).isEqualTo(d("2026-07-10"));
        assertThat(task.getBaseDate()).isEqualTo(d("2026-06-30"));
        assertThat(result.preservedCompleted()).isEqualTo(1);
    }
}