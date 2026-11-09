package com.axportal.holiday;

import java.time.Clock;
import java.time.Year;
import java.time.ZoneId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 올해부터 2년 뒤까지 공휴일을 매일 갱신한다.
 * 제공 측이 2년 뒤 공휴일까지 미리 올리고 임시공휴일은 하루 안에 반영하므로(활용가이드 v1.4), 매일 확인한다.
 * 마감은 과정 등록 때 계산되므로, 해를 넘기는 과정도 등록 시점에 공휴일이 들어 있어야 한다.
 * 서비스 시작 때도 한 번 돌려, 장비가 꺼져 있어 놓친 실행을 메운다.
 */
@Component
public class HolidayScheduler {

    private static final Logger log = LoggerFactory.getLogger(HolidayScheduler.class);
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final HolidayService holidayService;
    private final HolidayApiClient apiClient;
    private final Clock clock;

    @Autowired
    public HolidayScheduler(HolidayService holidayService, HolidayApiClient apiClient) {
        this(holidayService, apiClient, Clock.system(KST));
    }

    /** 테스트에서 시각을 고정하기 위한 생성자. */
    HolidayScheduler(HolidayService holidayService, HolidayApiClient apiClient, Clock clock) {
        this.holidayService = holidayService;
        this.apiClient = apiClient;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Scheduled(cron = "${app.holiday.refresh-cron}", zone = "Asia/Seoul")
    public void refresh() {
        // 키가 없는 개발 환경에서도 서비스는 정상으로 떠야 하므로 건너뛰기만 한다
        if (!apiClient.isConfigured()) {
            log.warn("HOLIDAY_API_KEY가 없어 공휴일 자동 갱신을 건너뜁니다");
            return;
        }

        // 서버 시간대와 관계없이 KST 기준 연도를 쓴다. UTC 12/31 15:00 이후는 이미 다음 해다
        int thisYear = Year.now(clock.withZone(KST)).getValue();
        for (int year = thisYear; year <= thisYear + 2; year++) {
            try {
                HolidayService.RefreshResult result = holidayService.refresh(year);
                log.info("공휴일 갱신 year={} added={} unchanged={} removed={}",
                        year, result.added(), result.unchanged(), result.removed());
            } catch (RuntimeException e) {
                // 한 해가 실패해도 다음 해는 시도한다. 키가 로그에 남지 않도록 예외 메시지만 쓴다
                log.warn("공휴일 갱신 실패 year={}: {}", year, e.getMessage());
            }
        }
    }
}
