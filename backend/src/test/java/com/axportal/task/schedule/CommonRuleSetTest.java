package com.axportal.task.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import com.axportal.holiday.Holiday;
import com.axportal.task.TaskGenerator;
import com.axportal.task.TaskGenerator.CourseSchedule;
import com.axportal.task.TaskRescheduler;
import com.axportal.task.domain.Task;
import com.axportal.task.schedule.DueDateCalculator.Due;
import com.axportal.task.schedule.MonthlyCycleCalculator.Cycle;
import com.axportal.template.domain.TaskTemplate;
import com.axportal.template.domain.TemplateBase;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * 운영 측 공통 테스트 세트. 프로젝트 명세서의 "운영 측 공통 테스트 세트" 표를 옮긴 것이다.
 *
 * 번호는 표와 같다. 기대값을 고쳐서 통과시키지 않는다. 떨어지면 구현을 고친다.
 * 운영 측이 세트를 늘리면 여기에 번호를 이어 붙인다.
 *
 * 이 세트에서 공휴일로 보는 날은 아래 다섯이고, 목록에 없는 날은 토·일만 쉬는 날이다.
 * 실제 holidays 테이블을 읽지 않고 이 다섯으로 고정한다. DB 상태에 따라 결과가
 * 달라지면 세트가 아니다.
 *
 * 당긴 사유는 검사하지 않는다. 표의 사유 칸이 "공휴일, 이어서 주말과 공휴일" 같은
 * 문장이라 배열의 기대값을 알 수 없다. 사유는 각 계산기의 테스트가 본다.
 */
class CommonRuleSetTest {

    private static final Holidays HOLIDAYS = Holidays.from(List.of(
            holiday("2026-10-03"),
            holiday("2026-10-05"),
            holiday("2026-10-09"),
            holiday("2026-12-25"),
            holiday("2027-01-01")));

    /** 세트에 이름이 없어 예시 값을 넣는다. 영업일 판정에 쓰이지 않는다. */
    private static Holiday holiday(String iso) {
        return new Holiday(LocalDate.parse(iso), "공휴일", Holiday.Source.API);
    }

    private static LocalDate d(String iso) {
        return LocalDate.parse(iso);
    }

    // =====================================================
    // 1. 마감 계산 (마감 = 기준일 + 오프셋, 쉬는 날이면 전 영업일)
    // =====================================================

    @DisplayName("마감 계산 R01~R11")
    @ParameterizedTest(name = "{0} 기준일 {1} 오프셋 {2} → 계산일 {3} 마감일 {4}")
    @CsvSource({
            "R01, 2026-10-14,    0, 2026-10-14, 2026-10-14",
            "R02, 2026-10-20,   -3, 2026-10-17, 2026-10-16",
            "R03, 2026-10-12,   -7, 2026-10-05, 2026-10-02",
            "R04, 2026-10-16,   -7, 2026-10-09, 2026-10-08",
            "R05, 2026-10-03,    0, 2026-10-03, 2026-10-02",
            "R06, 2026-11-30,  -28, 2026-11-02, 2026-11-02",
            "R07, 2026-11-30,    6, 2026-12-06, 2026-12-04",
            "R08, 2026-12-24,    1, 2026-12-25, 2026-12-24",
            "R09, 2026-12-31,    1, 2027-01-01, 2026-12-31",
            "R10, 2026-12-21,   10, 2026-12-31, 2026-12-31",
            "R11, 2026-11-27,  212, 2027-06-27, 2027-06-25",
    })
    void 마감_계산(String no, LocalDate baseDate, int offsetDays,
               LocalDate expectedRaw, LocalDate expectedDue) {
        Due due = DueDateCalculator.compute(baseDate, offsetDays, HOLIDAYS);

        assertThat(due.rawDate()).as("%s 계산일", no).isEqualTo(expectedRaw);
        assertThat(due.dueDate()).as("%s 마감일", no).isEqualTo(expectedDue);
    }

    // =====================================================
    // 2. 월 주기 (주기 자체는 당기지 않음)
    // =====================================================

    @DisplayName("월 주기 M01~M04")
    @ParameterizedTest(name = "{0} {1} ~ {2}")
    @CsvSource(delimiter = '|', value = {
            "M01 | 2026-10-22 | 2027-01-15 | "
                    + "2026-10-22~2026-11-21, 2026-11-22~2026-12-21, 2026-12-22~2027-01-15",
            "M02 | 2027-01-31 | 2027-05-15 | "
                    + "2027-01-31~2027-02-28, 2027-03-01~2027-03-31, "
                    + "2027-04-01~2027-04-30, 2027-05-01~2027-05-15",
            "M03 | 2028-01-30 | 2028-04-10 | "
                    + "2028-01-30~2028-02-29, 2028-03-01~2028-03-31, 2028-04-01~2028-04-10",
            "M04 | 2026-12-15 | 2027-02-20 | "
                    + "2026-12-15~2027-01-14, 2027-01-15~2027-02-14, 2027-02-15~2027-02-20",
    })
    void 월_주기(String no, LocalDate startDate, LocalDate endDate, String expected) {
        String actual = MonthlyCycleCalculator.cycles(startDate, endDate).stream()
                .map(cycle -> cycle.start() + "~" + cycle.end())
                .collect(Collectors.joining(", "));

        assertThat(actual).as("%s 주기", no).isEqualTo(expected);
    }

    @Test
    @DisplayName("M05 주기는 당기지 않고 그 주기 할 일 마감만 당긴다")
    void 주기는_당기지_않는다() {
        Cycle first = MonthlyCycleCalculator.cycles(d("2026-10-22"), d("2027-01-15")).get(0);
        assertThat(first.end()).as("M01 첫 주기 종료일").isEqualTo(d("2026-11-21"));

        Due due = DueDateCalculator.compute(first.end(), 0, HOLIDAYS);

        // 주기 종료일은 11-21 토요일 그대로 두고, 할 일 마감만 11-20 금요일로 당긴다
        assertThat(due.rawDate()).as("M05 계산일").isEqualTo(d("2026-11-21"));
        assertThat(due.dueDate()).as("M05 마감일").isEqualTo(d("2026-11-20"));
    }

    // =====================================================
    // 3. 일정 변경
    //
    // C03~C05는 가져오기(IMP)라 아직 없다. C01·C02도 "변경 이력 1건"과 "취소 기록"은
    // 감사 로그와 처리 기록이 붙어야 확인할 수 있어, 여기서는 마감과 확인 해제만 본다.
    // =====================================================

    /** 종료일 기준 +1일짜리 할 일 하나를 만든다. */
    private static Task endPlusOne(LocalDate courseEnd) {
        TaskTemplate template = TaskTemplate.create(1L, "TPL-A", "예시 할 일", "정산", 7L,
                List.of(), TemplateBase.END, 1, null, null, null, null, null, false, true);
        CourseSchedule schedule = new CourseSchedule(1L, 10L, d("2026-11-24"), courseEnd, true);
        return TaskGenerator.generate(schedule, List.of(template), HOLIDAYS).get(0);
    }

    @Test
    @DisplayName("C01 종료일을 바꾸면 미완료 마감만 재계산하고 완료 건은 그대로 둔다")
    void 일정_변경은_미완료만_재계산한다() {
        Task completed = endPlusOne(d("2026-12-24"));
        Task pending = endPlusOne(d("2026-12-24"));
        // 12-24 + 1 = 12-25는 공휴일이라 둘 다 12-24로 당겨져 있다
        assertThat(pending.getDueDate()).as("변경 전 마감").isEqualTo(d("2026-12-24"));
        completed.complete(99L);

        CourseSchedule changed = new CourseSchedule(1L, 10L, d("2026-11-24"), d("2026-12-30"), true);
        TaskRescheduler.Result result =
                TaskRescheduler.forSchedule(List.of(completed, pending), changed, HOLIDAYS);

        // 12-30 + 1 = 12-31 목요일. 쉬는 날이 아니라 그대로다
        assertThat(pending.getDueDate()).as("C01 미완료 건").isEqualTo(d("2026-12-31"));
        assertThat(completed.getDueDate()).as("C01 완료 건").isEqualTo(d("2026-12-24"));
        assertThat(result.preservedCompleted()).as("C01 유지한 완료 건수").isEqualTo(1);
        assertThat(result.changed()).as("C01 바뀐 건수").isEqualTo(1);
    }

    @Test
    @DisplayName("C02 완료를 취소하면 리더 확인도 풀리고 새 일정 기준 마감을 쓴다")
    void 완료를_취소하면_확인도_풀린다() {
        Task task = endPlusOne(d("2026-12-24"));
        task.complete(99L);
        task.review(98L);

        task.cancelComplete();
        assertThat(task.isReviewed()).as("C02 리더 확인").isFalse();
        assertThat(task.isDone()).as("C02 완료 상태").isFalse();

        CourseSchedule changed = new CourseSchedule(1L, 10L, d("2026-11-24"), d("2026-12-30"), true);
        TaskRescheduler.forSchedule(List.of(task), changed, HOLIDAYS);

        assertThat(task.getDueDate()).as("C02 마감").isEqualTo(d("2026-12-31"));
    }
}