package com.axportal.task.schedule;

import com.axportal.holiday.Holiday;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * 휴일 달력. 영업일 판정은 그 날짜에 행이 하나라도 있으면 휴일이다.
 *
 * source가 종류를 가른다. API는 공휴일 API로 받은 날, MANUAL은 관리자가 넣은
 * 회사 휴무일이다(명세 13절 OPS02·OPS03, 15절 Holiday). 수동 등록은 회사
 * 휴무일 전용이고, API로 받은 공휴일은 수동으로 지울 수 없다.
 *
 * 계산기가 날짜마다 DB를 때리지 않도록 필요한 기간을 한 번에 읽어 이 객체에
 * 담아 넘긴다. HolidayRepository.findByDateBetween이 그 조회다.
 */
public final class Holidays {

    private static final Holidays NONE = new Holidays(Map.of());

    private final Map<LocalDate, ShiftReason> byDate;

    private Holidays(Map<LocalDate, ShiftReason> byDate) {
        this.byDate = byDate;
    }

    /** 휴일을 읽지 않고 토·일만 따질 때 쓴다. 테스트에서도 쓴다. */
    public static Holidays none() {
        return NONE;
    }

    public static Holidays of(Map<LocalDate, ShiftReason> byDate) {
        return new Holidays(Map.copyOf(byDate));
    }

    /**
     * 같은 날짜에 행이 여럿일 수 있다. 공휴일 이름이 둘인 날이 있고, 회사 휴무일이
     * 있는 날의 공휴일도 자동 갱신이 저장한다(명세 OPS02).
     *
     * 영업일 판정은 합집합이라 어느 쪽을 집어도 결과가 같다. 사유를 무엇으로
     * 적을지는 명세에 없어 공휴일로 둔다. 더 알려진 사유다.
     */
    public static Holidays from(Collection<Holiday> holidays) {
        Map<LocalDate, ShiftReason> byDate = new HashMap<>();
        for (Holiday holiday : holidays) {
            byDate.merge(holiday.getDate(), reasonOf(holiday.getSource()), Holidays::stronger);
        }
        return new Holidays(Map.copyOf(byDate));
    }

    private static ShiftReason reasonOf(Holiday.Source source) {
        return source == Holiday.Source.API
                ? ShiftReason.PUBLIC_HOLIDAY
                : ShiftReason.COMPANY_HOLIDAY;
    }

    private static ShiftReason stronger(ShiftReason a, ShiftReason b) {
        return a == ShiftReason.PUBLIC_HOLIDAY || b == ShiftReason.PUBLIC_HOLIDAY
                ? ShiftReason.PUBLIC_HOLIDAY
                : ShiftReason.COMPANY_HOLIDAY;
    }

    public boolean isHoliday(LocalDate date) {
        return byDate.containsKey(date);
    }

    /** 휴일이 아니면 null이다. */
    public ShiftReason reasonFor(LocalDate date) {
        return byDate.get(date);
    }
}