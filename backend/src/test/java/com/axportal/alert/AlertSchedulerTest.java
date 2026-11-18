package com.axportal.alert;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.axportal.holiday.HolidayRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * 언제 보내는지(#113). 매분 깨어나 "영업일, 발송 시각 지남, 오늘 아직 안 보냄"일 때만 보낸다.
 * 서비스가 꺼져 있다 09:00 뒤에 켜져도 다음 깨어남에서 한 번 보낸다. 지난 날 몫은 몰아 보내지 않는다.
 *
 * 2026-11-18은 수요일, 11-21은 토요일이다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@Transactional
class AlertSchedulerTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final LocalDate WEDNESDAY = LocalDate.of(2026, 11, 18);

    @Autowired JdbcTemplate jdbc;
    @Autowired HolidayRepository holidayRepository;
    // 스프링 빈을 가짜로 바꾸지 않는다. 바꾸면 실제 AlertScheduler 빈도 매분 같은 가짜를 쓰게 되어,
    // 분 경계에 걸린 테스트가 가끔 실패한다. 여기서 만든 가짜는 이 테스트의 스케줄러만 쓴다
    private final AlertDigestService service = mock(AlertDigestService.class);
    private final WebhookSender sender = mock(WebhookSender.class);

    @BeforeEach
    void configured() {
        when(sender.isConfigured()).thenReturn(true);
    }

    private AlertScheduler at(LocalDate date, String time) {
        Clock clock = Clock.fixed(ZonedDateTime.of(date, LocalTime.parse(time), KST).toInstant(), KST);
        return new AlertScheduler(service, sender, holidayRepository, jdbc, LocalTime.of(9, 0), clock);
    }

    @Test
    void 영업일_발송_시각이_지나면_한_번_보낸다() {
        at(WEDNESDAY, "09:00").tick();
        at(WEDNESDAY, "09:01").tick();

        verify(service, times(1)).send(WEDNESDAY);
    }

    @Test
    void 발송_시각_전에는_보내지_않는다() {
        at(WEDNESDAY, "08:59").tick();

        verify(service, never()).send(any());
    }

    @Test
    void 켜진_시각이_늦어도_그날_아직_안_보냈으면_보낸다() {
        // 어제 보낸 기록만 있다. 오늘 15시에 켜졌다
        at(WEDNESDAY.minusDays(1), "09:00").tick();
        at(WEDNESDAY, "15:00").tick();

        verify(service).send(WEDNESDAY);
    }

    @Test
    void 지난_날_몫은_몰아_보내지_않는다() {
        at(WEDNESDAY.minusDays(3), "09:00").tick();
        at(WEDNESDAY, "09:00").tick();

        verify(service, never()).send(WEDNESDAY.minusDays(1));
        verify(service, never()).send(WEDNESDAY.minusDays(2));
    }

    @Test
    void 토요일에는_보내지_않는다() {
        at(LocalDate.of(2026, 11, 21), "09:00").tick();

        verify(service, never()).send(any());
    }

    @Test
    void 공휴일과_회사_휴무일에는_보내지_않는다() {
        jdbc.update("INSERT INTO holidays (holiday_date, name, source) VALUES (?, '휴일 1', 'MANUAL')",
                java.sql.Date.valueOf(WEDNESDAY));

        at(WEDNESDAY, "09:00").tick();

        verify(service, never()).send(any());
    }

    @Test
    void 웹훅_주소가_없으면_보내지_않는다() {
        when(sender.isConfigured()).thenReturn(false);

        at(WEDNESDAY, "09:00").tick();

        verify(service, never()).send(any());
    }
}
