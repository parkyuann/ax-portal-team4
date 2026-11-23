package com.axportal.task.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.axportal.task.schedule.MonthlyCycleCalculator.Cycle;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 월 주기. DB를 타지 않는 순수 계산이라 스프링 없이 돌린다. */
class MonthlyCycleCalculatorTest {

    private static LocalDate d(String iso) {
        return LocalDate.parse(iso);
    }

    @Test
    @DisplayName("한 달 과정은 주기가 하나다")
    void 한_달이면_한_주기다() {
        // 01-15의 한 달 뒤 02-15의 전날인 02-14가 주기 끝이다
        List<Cycle> cycles = MonthlyCycleCalculator.cycles(d("2026-01-15"), d("2026-02-14"));

        assertThat(cycles).containsExactly(new Cycle(1, d("2026-01-15"), d("2026-02-14")));
    }

    @Test
    @DisplayName("말일 시작은 다음 달 말일까지다")
    void 말일_시작을_처리한다() {
        // 01-31의 한 달 뒤 02-31은 없어서 02-28이 주기 끝이다
        List<Cycle> cycles = MonthlyCycleCalculator.cycles(d("2026-01-31"), d("2026-04-30"));

        assertThat(cycles).containsExactly(
                new Cycle(1, d("2026-01-31"), d("2026-02-28")),
                new Cycle(2, d("2026-03-01"), d("2026-03-31")),
                new Cycle(3, d("2026-04-01"), d("2026-04-30")));
    }

    @Test
    @DisplayName("윤년 2월도 말일로 맞춘다")
    void 윤년을_처리한다() {
        // 2028은 윤년이라 01-31의 한 달 뒤가 02-29다
        List<Cycle> cycles = MonthlyCycleCalculator.cycles(d("2028-01-31"), d("2028-02-29"));

        assertThat(cycles).containsExactly(new Cycle(1, d("2028-01-31"), d("2028-02-29")));
    }

    @Test
    @DisplayName("마지막 주기는 과정 종료일로 자른다")
    void 마지막_주기를_자른다() {
        // 두 번째 주기가 이틀짜리로 남아도 만든다
        List<Cycle> cycles = MonthlyCycleCalculator.cycles(d("2026-01-15"), d("2026-02-16"));

        assertThat(cycles).containsExactly(
                new Cycle(1, d("2026-01-15"), d("2026-02-14")),
                new Cycle(2, d("2026-02-15"), d("2026-02-16")));
    }

    @Test
    @DisplayName("하루짜리 과정도 주기가 하나다")
    void 하루_과정을_처리한다() {
        List<Cycle> cycles = MonthlyCycleCalculator.cycles(d("2026-01-15"), d("2026-01-15"));

        assertThat(cycles).containsExactly(new Cycle(1, d("2026-01-15"), d("2026-01-15")));
    }

    @Test
    @DisplayName("반년 과정은 주기 번호가 이어진다")
    void 주기_번호가_이어진다() {
        List<Cycle> cycles = MonthlyCycleCalculator.cycles(d("2026-01-01"), d("2026-06-30"));

        assertThat(cycles).hasSize(6);
        assertThat(cycles.get(0)).isEqualTo(new Cycle(1, d("2026-01-01"), d("2026-01-31")));
        assertThat(cycles.get(5)).isEqualTo(new Cycle(6, d("2026-06-01"), d("2026-06-30")));
    }

    @Test
    @DisplayName("시작일이 종료일보다 늦으면 거부한다")
    void 뒤집힌_기간은_거부한다() {
        assertThatThrownBy(() -> MonthlyCycleCalculator.cycles(d("2026-02-01"), d("2026-01-31")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}