package com.axportal.task;

import com.axportal.holiday.HolidayRepository;
import com.axportal.task.schedule.DueDateCalculator;
import com.axportal.task.schedule.Holidays;
import java.time.Clock;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 내 할 일(TSK01)과 담당자 홈(HOM01)이 같은 경계로 마감 상태를 가르도록 한 곳에서 구한다.
 * 두 화면의 숫자가 어긋나면 홈의 임박 건수와 목록의 임박 건수가 달라 보인다.
 */
@Component
@RequiredArgsConstructor
public class DeadlineBoundsProvider {

    private static final int WITHIN_DAYS = 7;

    /**
     * 마감 임박으로 볼 영업일 수.
     *
     * 원래는 settings의 due_soon_days다. 설정 API(F20)가 권장 기능이라 아직 없어
     * 설정값으로 둔다. F20이 붙으면 이 필드를 설정 조회로 바꾸면 되고 쓰는 쪽은
     * 그대로다.
     */
    @Value("${app.task.due-soon-days:3}")
    private int dueSoonDays;

    private final HolidayRepository holidayRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public DeadlineBounds current() {
        LocalDate today = LocalDate.now(clock);
        // 임박 경계를 영업일로 세려면 그 구간의 쉬는 날이 필요하다. 넉넉히 읽어 둔다
        LocalDate until = today.plusDays(Math.max(30L, dueSoonDays * 3L));
        Holidays holidays = Holidays.from(holidayRepository.findByDateBetween(today, until));
        return new DeadlineBounds(today,
                DueDateCalculator.businessDaysAfter(today, dueSoonDays, holidays),
                today.plusDays(WITHIN_DAYS));
    }
}