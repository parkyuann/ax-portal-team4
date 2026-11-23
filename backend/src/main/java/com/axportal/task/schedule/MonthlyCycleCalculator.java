package com.axportal.task.schedule;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 월 주기 계산(명세 16절 월 주기).
 *
 *   첫 주기는 과정 시작일부터, 끝은 한 달 뒤 같은 날짜의 전날
 *   그 날짜가 없으면 다음 달 말일
 *   다음 주기는 직전 종료일+1
 *   마지막 주기는 과정 종료일로 자른다
 *
 * CYCLE_END 템플릿이 주기마다 할 일을 하나씩 만든다. 주기 경계는 휴일을 따지지
 * 않는다. 마감만 영업일로 당긴다.
 *
 * 마지막 주기가 며칠짜리로 남아도 그대로 만든다. 버리는 기준을 정하면 그 기준을
 * 또 정해야 하고 명세에 근거가 없다.
 */
public final class MonthlyCycleCalculator {

    private MonthlyCycleCalculator() {
    }

    /** cycleNo는 1부터다. tasks.cycle_no의 0은 주기 없는 할 일이 쓴다. */
    public record Cycle(int cycleNo, LocalDate start, LocalDate end) {
    }

    public static List<Cycle> cycles(LocalDate startDate, LocalDate endDate) {
        if (startDate.isAfter(endDate)) {
            throw new IllegalArgumentException(
                    "과정 시작일이 종료일보다 늦습니다: " + startDate + " ~ " + endDate);
        }

        List<Cycle> cycles = new ArrayList<>();
        LocalDate start = startDate;
        int cycleNo = 1;
        while (!start.isAfter(endDate)) {
            LocalDate end = endOf(start);
            if (end.isAfter(endDate)) {
                end = endDate;
            }
            cycles.add(new Cycle(cycleNo, start, end));
            cycleNo++;
            start = end.plusDays(1);
        }
        return List.copyOf(cycles);
    }

    /**
     * plusMonths는 없는 날짜를 그 달 말일로 줄인다. 1월 31일의 한 달 뒤는 2월
     * 28일이다. 줄어들었으면 그 말일이 주기 끝이고, 줄어들지 않았으면 같은
     * 날짜의 전날이 끝이다.
     */
    private static LocalDate endOf(LocalDate start) {
        LocalDate nextMonth = start.plusMonths(1);
        boolean clamped = nextMonth.getDayOfMonth() != start.getDayOfMonth();
        return clamped ? nextMonth : nextMonth.minusDays(1);
    }
}