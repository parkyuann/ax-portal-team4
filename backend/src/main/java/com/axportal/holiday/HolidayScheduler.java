package com.axportal.holiday;

import com.axportal.alert.WebhookSender;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 올해부터 2년 뒤까지 공휴일을 매일 갱신한다.
 * 제공 측이 2년 뒤 공휴일까지 미리 올리고 임시공휴일은 하루 안에 반영하므로(활용가이드 v1.4), 매일 확인한다.
 * 마감은 과정 등록 때 계산되므로, 해를 넘기는 과정도 등록 시점에 공휴일이 들어 있어야 한다.
 * 서비스 시작 때도 한 번 돌려, 장비가 꺼져 있어 놓친 실행을 메운다.
 *
 * 갱신이 실패하면 마감 알림과 같은 메신저 채널로 알린다(#36). 키가 만료되면 로그만으로는 아무도 모른 채
 * 새 공휴일이 빠지고, 그 날에 마감이 잡힌다. 마지막 성공일은 settings에 남겨 알림에 함께 적는다.
 */
@Component
public class HolidayScheduler {

    static final String LAST_SUCCESS_KEY = "holiday_last_success_date";

    private static final Logger log = LoggerFactory.getLogger(HolidayScheduler.class);
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final HolidayService holidayService;
    private final HolidayApiClient apiClient;
    private final WebhookSender sender;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    @Autowired
    public HolidayScheduler(HolidayService holidayService, HolidayApiClient apiClient,
                            WebhookSender sender, JdbcTemplate jdbc) {
        this(holidayService, apiClient, sender, jdbc, Clock.system(KST));
    }

    /** 테스트에서 시각을 고정하기 위한 생성자. */
    HolidayScheduler(HolidayService holidayService, HolidayApiClient apiClient,
                     WebhookSender sender, JdbcTemplate jdbc, Clock clock) {
        this.holidayService = holidayService;
        this.apiClient = apiClient;
        this.sender = sender;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Scheduled(cron = "${app.holiday.refresh-cron}", zone = "Asia/Seoul")
    public void refresh() {
        // 키가 없는 개발 환경에서도 서비스는 정상으로 떠야 하므로 건너뛰기만 한다.
        // 알림도 보내지 않는다. 키 없이 시연하는 환경에서 매일 알림이 가면 소음이다
        if (!apiClient.isConfigured()) {
            log.warn("HOLIDAY_API_KEY가 없어 공휴일 자동 갱신을 건너뜁니다");
            return;
        }

        // 서버 시간대와 관계없이 KST 기준 날짜를 쓴다. UTC 12/31 15:00 이후는 이미 다음 해다
        LocalDate today = LocalDate.now(clock.withZone(KST));
        int thisYear = today.getYear();
        List<Integer> failedYears = new ArrayList<>();
        for (int year = thisYear; year <= thisYear + 2; year++) {
            try {
                HolidayService.RefreshResult result = holidayService.refresh(year);
                log.info("공휴일 갱신 year={} added={} unchanged={} removed={}",
                        year, result.added(), result.unchanged(), result.removed());
            } catch (RuntimeException e) {
                // 한 해가 실패해도 다음 해는 시도한다. 키가 로그에 남지 않도록 예외 메시지만 쓴다
                log.warn("공휴일 갱신 실패 year={}: {}", year, e.getMessage());
                failedYears.add(year);
            }
        }

        if (failedYears.isEmpty()) {
            markSuccess(today);
        } else {
            alertFailure(failedYears);
        }
    }

    private void markSuccess(LocalDate today) {
        jdbc.update("""
                INSERT INTO settings (setting_key, setting_value) VALUES (?, ?)
                ON CONFLICT (setting_key) DO UPDATE
                   SET setting_value = EXCLUDED.setting_value, updated_at = now()
                """, LAST_SUCCESS_KEY, today.toString());
    }

    // ponytail: 실패한 실행마다 한 통(매일 04:00 + 서비스 시작). 같은 날 재시작하면 한 번 더 간다.
    // 재시작은 배포 때뿐이라 받아들인다. 잦아지면 settings에 알린 날짜를 남겨 하루 1통으로 줄인다
    private void alertFailure(List<Integer> failedYears) {
        if (!sender.isConfigured()) {
            return;
        }
        List<String> lastSuccess = jdbc.queryForList(
                "SELECT setting_value FROM settings WHERE setting_key = ?", String.class, LAST_SUCCESS_KEY);
        String text = "[공휴일 갱신 실패] 특일정보 API에서 " + failedYears + "년 공휴일을 받지 못했습니다. 마지막 성공: "
                + (lastSuccess.isEmpty() ? "없음" : lastSuccess.get(0))
                + ". 키 만료나 제공 측 장애일 수 있으니 배포 가이드 2.3절을 확인하세요. 그동안 새 공휴일은 마감 계산에 들어가지 않습니다.";
        try {
            sender.send(text);
        } catch (RuntimeException e) {
            // 서비스 시작 때도 도는 메서드라 메신저 장애가 기동을 막으면 안 된다
            log.warn("공휴일 갱신 실패 알림 전송 실패: {}", e.getMessage());
        }
    }
}
