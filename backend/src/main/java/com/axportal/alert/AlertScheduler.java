package com.axportal.alert;

import com.axportal.holiday.HolidayRepository;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 마감 알림을 언제 보낼지 정한다(#113).
 *
 * 매분 깨어나 "영업일이고, 발송 시각(기본 09:00 KST)이 지났고, 오늘 아직 안 보냈다"일 때만 보낸다.
 * 정해진 시각 한 번만 도는 cron으로 두면 그 시각에 서비스가 꺼져 있던 날을 놓친다.
 * 매분 확인하면 켜진 직후 깨어남이 그날 몫을 한 번 보내 준다(명세 트러블슈팅 Q5).
 * 지난 날 몫은 몰아 보내지 않는다(운영 측 답변 2026-11-16). 오늘 날짜로만 보낸다.
 *
 * "오늘 보냈다"는 settings의 alert_last_run_date로 안다. 다만 진짜 중복 방지는
 * AlertDigestService의 alerts 유일 키가 한다. 여기 날짜는 매분 목록을 다시 만들지 않으려는 것이다.
 */
@Component
public class AlertScheduler {

    private static final Logger log = LoggerFactory.getLogger(AlertScheduler.class);
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final String LAST_RUN_KEY = "alert_last_run_date";

    private final AlertDigestService service;
    private final WebhookSender sender;
    private final HolidayRepository holidayRepository;
    private final JdbcTemplate jdbc;
    private final LocalTime sendTime;
    private final Clock clock;

    @Autowired
    public AlertScheduler(AlertDigestService service, WebhookSender sender, HolidayRepository holidayRepository,
                          JdbcTemplate jdbc, @Value("${app.alert.send-time:09:00}") LocalTime sendTime) {
        this(service, sender, holidayRepository, jdbc, sendTime, Clock.system(KST));
    }

    /** 테스트에서 시각을 고정하기 위한 생성자. */
    AlertScheduler(AlertDigestService service, WebhookSender sender, HolidayRepository holidayRepository,
                   JdbcTemplate jdbc, LocalTime sendTime, Clock clock) {
        this.service = service;
        this.sender = sender;
        this.holidayRepository = holidayRepository;
        this.jdbc = jdbc;
        this.sendTime = sendTime;
        this.clock = clock;
    }

    @Scheduled(cron = "0 * * * * *", zone = "Asia/Seoul")
    public void tick() {
        // 서버 시간대와 관계없이 KST로 판단한다
        LocalDateTime now = LocalDateTime.now(clock.withZone(KST));
        LocalDate today = now.toLocalDate();
        if (!sender.isConfigured() || now.toLocalTime().isBefore(sendTime)
                || !isBusinessDay(today) || alreadyRan(today)) {
            return;
        }
        int sent = service.send(today);
        markRan(today);
        log.info("마감 알림 발송 date={} messages={}", today, sent);
    }

    private boolean isBusinessDay(LocalDate date) {
        DayOfWeek day = date.getDayOfWeek();
        return day != DayOfWeek.SATURDAY && day != DayOfWeek.SUNDAY
                && holidayRepository.findByDateBetween(date, date).isEmpty();
    }

    private boolean alreadyRan(LocalDate today) {
        List<String> value = jdbc.queryForList(
                "SELECT setting_value FROM settings WHERE setting_key = ?", String.class, LAST_RUN_KEY);
        return !value.isEmpty() && !LocalDate.parse(value.get(0)).isBefore(today);
    }

    private void markRan(LocalDate today) {
        jdbc.update("""
                INSERT INTO settings (setting_key, setting_value) VALUES (?, ?)
                ON CONFLICT (setting_key) DO UPDATE
                   SET setting_value = EXCLUDED.setting_value, updated_at = now()
                """, LAST_RUN_KEY, today.toString());
    }
}
