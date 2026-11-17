package com.axportal.task.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import com.axportal.holiday.Holiday;
import com.axportal.task.schedule.DueDateCalculator.Due;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 마감 계산. DB를 타지 않는 순수 계산이라 스프링 없이 돌린다.
 *
 * 2026년 3월 첫 주 요일은 이렇다. 02 월, 03 화, 04 수, 05 목, 06 금, 07 토, 08 일.
 */
class DueDateCalculatorTest {

    private static LocalDate d(String iso) {
        return LocalDate.parse(iso);
    }

    private static Holiday api(LocalDate date, String name) {
        return new Holiday(date, name, Holiday.Source.API);
    }

    private static Holiday manual(LocalDate date, String name) {
        return new Holiday(date, name, Holiday.Source.MANUAL);
    }

    @Test
    @DisplayName("평일이면 그대로 둔다")
    void 평일은_당기지_않는다() {
        Due due = DueDateCalculator.compute(d("2026-03-02"), 3, Holidays.none());

        assertThat(due.rawDate()).isEqualTo(d("2026-03-05"));
        assertThat(due.dueDate()).isEqualTo(d("2026-03-05"));
        assertThat(due.reasons()).isEmpty();
    }

    @Test
    @DisplayName("일요일이면 금요일까지 당긴다")
    void 주말은_금요일로_당긴다() {
        Due due = DueDateCalculator.compute(d("2026-03-08"), 0, Holidays.none());

        assertThat(due.rawDate()).isEqualTo(d("2026-03-08"));
        assertThat(due.dueDate()).isEqualTo(d("2026-03-06"));
        assertThat(due.reasons()).containsExactly(ShiftReason.SUNDAY, ShiftReason.SATURDAY);
    }

    @Test
    @DisplayName("주말 앞이 공휴일이면 더 당긴다")
    void 연휴는_계속_당긴다() {
        Holidays holidays = Holidays.of(Map.of(d("2026-03-06"), ShiftReason.PUBLIC_HOLIDAY));

        Due due = DueDateCalculator.compute(d("2026-03-08"), 0, holidays);

        assertThat(due.dueDate()).isEqualTo(d("2026-03-05"));
        assertThat(due.reasons()).containsExactly(
                ShiftReason.SUNDAY, ShiftReason.SATURDAY, ShiftReason.PUBLIC_HOLIDAY);
    }

    @Test
    @DisplayName("같은 사유가 거듭돼도 한 번만 담는다")
    void 사유는_중복되지_않는다() {
        // 목·금을 연달아 공휴일로 두면 일요일에서 수요일까지 닷새를 당긴다
        Holidays holidays = Holidays.of(Map.of(
                d("2026-03-05"), ShiftReason.PUBLIC_HOLIDAY,
                d("2026-03-06"), ShiftReason.PUBLIC_HOLIDAY));

        Due due = DueDateCalculator.compute(d("2026-03-08"), 0, holidays);

        assertThat(due.dueDate()).isEqualTo(d("2026-03-04"));
        assertThat(due.reasons()).containsExactly(
                ShiftReason.SUNDAY, ShiftReason.SATURDAY, ShiftReason.PUBLIC_HOLIDAY);
    }

    @Test
    @DisplayName("손으로 넣은 휴일은 회사휴무일로 본다")
    void 수동_휴일은_회사휴무일이다() {
        Holidays holidays = Holidays.from(List.of(manual(d("2026-03-04"), "창립기념일")));

        Due due = DueDateCalculator.compute(d("2026-03-04"), 0, holidays);

        assertThat(due.dueDate()).isEqualTo(d("2026-03-03"));
        assertThat(due.reasons()).containsExactly(ShiftReason.COMPANY_HOLIDAY);
    }

    @Test
    @DisplayName("토요일이면서 공휴일이면 공휴일로 적는다")
    void 겹치면_공휴일로_적는다() {
        Holidays holidays = Holidays.from(List.of(api(d("2026-03-07"), "임시공휴일")));

        Due due = DueDateCalculator.compute(d("2026-03-07"), 0, holidays);

        assertThat(due.dueDate()).isEqualTo(d("2026-03-06"));
        assertThat(due.reasons()).containsExactly(ShiftReason.PUBLIC_HOLIDAY);
    }

    @Test
    @DisplayName("같은 날에 공휴일과 회사휴무일이 겹치면 공휴일로 본다")
    void 두_행이_겹치면_공휴일이다() {
        Holidays holidays = Holidays.from(List.of(
                manual(d("2026-03-04"), "창립기념일"),
                api(d("2026-03-04"), "임시공휴일")));

        Due due = DueDateCalculator.compute(d("2026-03-04"), 0, holidays);

        assertThat(due.reasons()).containsExactly(ShiftReason.PUBLIC_HOLIDAY);
    }

    @Test
    @DisplayName("음수 offset도 같은 규칙이다")
    void 음수_offset을_처리한다() {
        // END 기준 사흘 전처럼 음수가 들어온다
        Due due = DueDateCalculator.compute(d("2026-03-05"), -3, Holidays.none());

        assertThat(due.rawDate()).isEqualTo(d("2026-03-02"));
        assertThat(due.dueDate()).isEqualTo(d("2026-03-02"));
        assertThat(due.reasons()).isEmpty();
    }
}