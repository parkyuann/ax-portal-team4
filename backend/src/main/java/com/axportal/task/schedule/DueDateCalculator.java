package com.axportal.task.schedule;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 마감 계산(명세 16절 마감).
 *
 *   기준일 + 달력 일수 offset = 원래 날짜
 *   그 날이 토·일·공휴일·회사휴무일이면 전 영업일로 계속 당긴다
 *
 * 당기기만 하고 밀지 않는다. 미루면 그만큼 뒤 일정이 밀리기 때문이다.
 * 주기 자체는 당기지 않고 할 일 마감만 당긴다(명세 16절 월 주기).
 *
 * 원래 날짜와 사유를 함께 돌려주므로, 화면에서 "왜 이 날짜가 됐는지"를 보일 수
 * 있다. tasks.raw_date와 tasks.shift_reasons가 그 값을 담는다.
 *
 * ALWAYS 템플릿은 마감이 없어 이 계산을 타지 않는다.
 */
public final class DueDateCalculator {

    /**
     * 휴일 데이터가 잘못 들어와 끝없이 당기는 것을 막는 선이다.
     * 휴일을 읽어 올 기간을 정할 때도 쓴다. 이만큼 앞까지 읽어 두면 당기다가
     * 안 읽은 날짜로 넘어가는 일이 없다.
     */
    public static final int MAX_SHIFT_DAYS = 366;

    private DueDateCalculator() {
    }

    /**
     * @param rawDate 당기기 전 날짜
     * @param dueDate 당긴 뒤 마감
     * @param reasons 당긴 사유. 당긴 순서대로이고 같은 사유는 한 번만 담는다
     */
    public record Due(LocalDate rawDate, LocalDate dueDate, List<ShiftReason> reasons) {
    }

    public static Due compute(LocalDate baseDate, int offsetDays, Holidays holidays) {
        LocalDate rawDate = baseDate.plusDays(offsetDays);

        LocalDate dueDate = rawDate;
        Set<ShiftReason> reasons = new LinkedHashSet<>();
        for (int shifted = 0; ; shifted++) {
            ShiftReason reason = shiftReasonOf(dueDate, holidays);
            if (reason == null) {
                break;
            }
            if (shifted >= MAX_SHIFT_DAYS) {
                throw new IllegalStateException(
                        "영업일을 찾지 못했습니다. 휴일 데이터를 확인해 주세요: " + rawDate);
            }
            reasons.add(reason);
            dueDate = dueDate.minusDays(1);
        }

        return new Due(rawDate, dueDate, List.copyOf(reasons));
    }

    /**
     * from 다음 날부터 영업일을 세어 days번째 되는 날. days가 0이면 from 그대로다.
     *
     * 마감 임박(DUE_SOON) 경계를 구하는 데 쓴다. 명세 16절 알림이 "임박 N영업일
     * 이하"라 달력 날짜로는 못 센다. 경계 날짜를 먼저 구해 두면 할 일마다 영업일을
     * 세지 않고 마감일을 비교하기만 하면 된다.
     */
    public static LocalDate businessDaysAfter(LocalDate from, int days, Holidays holidays) {
        if (days < 0) {
            throw new IllegalArgumentException("영업일 수는 음수일 수 없습니다: " + days);
        }
        LocalDate date = from;
        int counted = 0;
        while (counted < days) {
            date = date.plusDays(1);
            if (shiftReasonOf(date, holidays) == null) {
                counted++;
            }
        }
        return date;
    }

    /** 영업일이면 null이다. 휴일이면서 주말이면 휴일로 본다. 사유가 더 구체적이다. */
    private static ShiftReason shiftReasonOf(LocalDate date, Holidays holidays) {
        ShiftReason holiday = holidays.reasonFor(date);
        if (holiday != null) {
            return holiday;
        }
        DayOfWeek day = date.getDayOfWeek();
        if (day == DayOfWeek.SATURDAY) {
            return ShiftReason.SATURDAY;
        }
        if (day == DayOfWeek.SUNDAY) {
            return ShiftReason.SUNDAY;
        }
        return null;
    }
}