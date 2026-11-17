package com.axportal.task;

import static org.assertj.core.api.Assertions.assertThat;

import com.axportal.holiday.Holiday;
import com.axportal.task.TaskGenerator.CourseSchedule;
import com.axportal.task.TaskGenerator.DateRange;
import com.axportal.task.domain.Task;
import com.axportal.task.domain.TaskStatus;
import com.axportal.task.schedule.Holidays;
import com.axportal.template.domain.TaskTemplate;
import com.axportal.template.domain.TemplateBase;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 할 일 생성. DB를 타지 않는 순수 계산이라 스프링 없이 돌린다.
 *
 * 쓰는 과정은 2026-03-02(월) ~ 2026-06-30(화)이다. 주기는 넷으로 나뉜다.
 *   1  03-02 ~ 04-01   2  04-02 ~ 05-01   3  05-02 ~ 06-01   4  06-02 ~ 06-30
 */
class TaskGeneratorTest {

    private static final Long BUSINESS_ID = 1L;
    private static final Long COURSE_ID = 10L;
    private static final Long AREA_ID = 7L;

    private static LocalDate d(String iso) {
        return LocalDate.parse(iso);
    }

    private static CourseSchedule course(boolean longCourse) {
        return new CourseSchedule(BUSINESS_ID, COURSE_ID,
                d("2026-03-02"), d("2026-06-30"), longCourse);
    }

    private static TaskTemplate template(TemplateBase base, int offset,
                                         Integer offsetLong, Integer offsetShort) {
        return TaskTemplate.create(BUSINESS_ID, "TPL-A", "수강생 등록", "등록", AREA_ID,
                List.of("세금"), base, offset, offsetLong, offsetShort,
                "교육팀", null, null, false, true);
    }

    private static TaskTemplate template(TemplateBase base, int offset) {
        return template(base, offset, null, null);
    }

    @Test
    @DisplayName("START는 과정 시작일을 기준으로 한 개를 만든다")
    void 시작일_기준으로_만든다() {
        List<Task> tasks = TaskGenerator.generate(
                course(true), List.of(template(TemplateBase.START, 3)), Holidays.none());

        assertThat(tasks).hasSize(1);
        Task task = tasks.get(0);
        assertThat(task.getBaseDate()).isEqualTo(d("2026-03-02"));
        assertThat(task.getOffsetDays()).isEqualTo(3);
        // 03-02 월 + 3일 = 03-05 목. 평일이라 그대로다
        assertThat(task.getRawDate()).isEqualTo(d("2026-03-05"));
        assertThat(task.getDueDate()).isEqualTo(d("2026-03-05"));
        assertThat(task.getShiftReasons()).isEmpty();
        assertThat(task.getCycleNo()).isZero();
        assertThat(task.getCycleStart()).isNull();
        assertThat(task.getStatus()).isEqualTo(TaskStatus.TODO);
        assertThat(task.getTitle()).isEqualTo("수강생 등록");
        assertThat(task.getAreaId()).isEqualTo(AREA_ID);
    }

    @Test
    @DisplayName("END는 과정 종료일을 기준으로 한다")
    void 종료일_기준으로_만든다() {
        List<Task> tasks = TaskGenerator.generate(
                course(true), List.of(template(TemplateBase.END, 10)), Holidays.none());

        Task task = tasks.get(0);
        assertThat(task.getBaseDate()).isEqualTo(d("2026-06-30"));
        // 06-30 화 + 10일 = 07-10 금
        assertThat(task.getRawDate()).isEqualTo(d("2026-07-10"));
        assertThat(task.getDueDate()).isEqualTo(d("2026-07-10"));
    }

    @Test
    @DisplayName("음수 offset은 과정 시작일보다 앞으로 간다")
    void 음수_offset은_앞으로_간다() {
        List<Task> tasks = TaskGenerator.generate(
                course(true), List.of(template(TemplateBase.START, -5)), Holidays.none());

        // 03-02 월 - 5일 = 02-25 수
        assertThat(tasks.get(0).getRawDate()).isEqualTo(d("2026-02-25"));
        assertThat(tasks.get(0).getDueDate()).isEqualTo(d("2026-02-25"));
    }

    @Test
    @DisplayName("CYCLE_END는 주기마다 하나씩 만든다")
    void 주기마다_만든다() {
        List<Task> tasks = TaskGenerator.generate(
                course(true), List.of(template(TemplateBase.CYCLE_END, 0)), Holidays.none());

        assertThat(tasks).hasSize(4);
        assertThat(tasks).extracting(Task::getCycleNo).containsExactly(1, 2, 3, 4);
        assertThat(tasks).extracting(Task::getCycleStart).containsExactly(
                d("2026-03-02"), d("2026-04-02"), d("2026-05-02"), d("2026-06-02"));
        assertThat(tasks).extracting(Task::getCycleEnd).containsExactly(
                d("2026-04-01"), d("2026-05-01"), d("2026-06-01"), d("2026-06-30"));
        // 기준일은 주기 종료일이다
        assertThat(tasks).extracting(Task::getBaseDate).containsExactly(
                d("2026-04-01"), d("2026-05-01"), d("2026-06-01"), d("2026-06-30"));
    }

    @Test
    @DisplayName("주기 마감도 주말이면 당긴다")
    void 주기_마감도_당긴다() {
        // 05-31 일을 기준일로 만들려고 주기 3의 종료일 06-01 월에서 하루를 뺀다
        List<Task> tasks = TaskGenerator.generate(
                course(true), List.of(template(TemplateBase.CYCLE_END, -1)), Holidays.none());

        Task third = tasks.get(2);
        assertThat(third.getRawDate()).isEqualTo(d("2026-05-31"));
        // 05-31 일 → 05-30 토 → 05-29 금
        assertThat(third.getDueDate()).isEqualTo(d("2026-05-29"));
        assertThat(third.getShiftReasons()).containsExactly("SUNDAY", "SATURDAY");
    }

    @Test
    @DisplayName("ALWAYS는 마감 없이 한 개만 만든다")
    void 상시_업무는_마감이_없다() {
        List<Task> tasks = TaskGenerator.generate(
                course(true), List.of(template(TemplateBase.ALWAYS, 3)), Holidays.none());

        assertThat(tasks).hasSize(1);
        Task task = tasks.get(0);
        assertThat(task.getBaseDate()).isNull();
        assertThat(task.getRawDate()).isNull();
        assertThat(task.getDueDate()).isNull();
        assertThat(task.getOffsetDays()).isZero();
        assertThat(task.getCycleNo()).isZero();
        assertThat(task.getShiftReasons()).isEmpty();
        assertThat(task.hasDueDate()).isFalse();
    }

    @Test
    @DisplayName("LONG 과정은 offsetLong을 쓴다")
    void 긴_과정은_긴_offset을_쓴다() {
        TaskTemplate template = template(TemplateBase.START, 3, 10, 1);

        List<Task> tasks = TaskGenerator.generate(course(true), List.of(template), Holidays.none());

        assertThat(tasks.get(0).getOffsetDays()).isEqualTo(10);
        // 03-02 월 + 10일 = 03-12 목
        assertThat(tasks.get(0).getRawDate()).isEqualTo(d("2026-03-12"));
    }

    @Test
    @DisplayName("SHORT 과정은 offsetShort를 쓴다")
    void 짧은_과정은_짧은_offset을_쓴다() {
        TaskTemplate template = template(TemplateBase.START, 3, 10, 1);

        List<Task> tasks = TaskGenerator.generate(course(false), List.of(template), Holidays.none());

        assertThat(tasks.get(0).getOffsetDays()).isEqualTo(1);
    }

    @Test
    @DisplayName("조건별 offset이 없으면 기본 offset을 쓴다")
    void 조건별이_없으면_기본을_쓴다() {
        List<Task> tasks = TaskGenerator.generate(
                course(true), List.of(template(TemplateBase.START, 3)), Holidays.none());

        assertThat(tasks.get(0).getOffsetDays()).isEqualTo(3);
    }

    @Test
    @DisplayName("내려둔 템플릿으로는 만들지 않는다")
    void 비활성_템플릿은_건너뛴다() {
        TaskTemplate inactive = TaskTemplate.create(BUSINESS_ID, "TPL-B", "교재 발송", "준비",
                AREA_ID, List.of(), TemplateBase.START, 0, null, null,
                null, null, null, false, false);

        List<Task> tasks = TaskGenerator.generate(
                course(true), List.of(inactive, template(TemplateBase.START, 3)), Holidays.none());

        assertThat(tasks).hasSize(1);
        assertThat(tasks.get(0).getTitle()).isEqualTo("수강생 등록");
    }

    @Test
    @DisplayName("템플릿이 없으면 빈 목록이다")
    void 템플릿이_없으면_비어_있다() {
        assertThat(TaskGenerator.generate(course(true), List.of(), Holidays.none())).isEmpty();
    }

    @Test
    @DisplayName("공휴일이 있으면 그만큼 더 당긴다")
    void 공휴일을_반영한다() {
        // 03-05 목을 공휴일로 두면 03-04 수로 당겨진다
        Holidays holidays = Holidays.from(List.of(
                new Holiday(d("2026-03-05"), "임시공휴일", Holiday.Source.API)));

        List<Task> tasks = TaskGenerator.generate(
                course(true), List.of(template(TemplateBase.START, 3)), holidays);

        assertThat(tasks.get(0).getRawDate()).isEqualTo(d("2026-03-05"));
        assertThat(tasks.get(0).getDueDate()).isEqualTo(d("2026-03-04"));
        assertThat(tasks.get(0).getShiftReasons()).containsExactly("PUBLIC_HOLIDAY");
    }

    @Test
    @DisplayName("휴일을 읽을 기간이 과정 밖까지 덮는다")
    void 휴일_기간이_과정_밖을_덮는다() {
        DateRange range = TaskGenerator.holidayWindow(course(true), List.of(
                template(TemplateBase.END, 10),
                template(TemplateBase.START, -5)));

        // 끝은 END의 원래 날짜인 07-10까지다
        assertThat(range.to()).isEqualTo(d("2026-07-10"));
        // 시작은 START의 원래 날짜 02-25에서 당길 수 있는 상한만큼 더 앞이다
        assertThat(range.from()).isEqualTo(d("2026-02-25").minusDays(366));
    }

    @Test
    @DisplayName("상시 업무만 있으면 기간은 과정 기간에서 넓히지 않는다")
    void 상시_업무는_기간을_넓히지_않는다() {
        DateRange range = TaskGenerator.holidayWindow(
                course(true), List.of(template(TemplateBase.ALWAYS, 3)));

        assertThat(range.to()).isEqualTo(d("2026-06-30"));
        assertThat(range.from()).isEqualTo(d("2026-03-02").minusDays(366));
    }
}