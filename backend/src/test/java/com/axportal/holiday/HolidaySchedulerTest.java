package com.axportal.holiday;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class HolidaySchedulerTest {

    private final HolidayService service = mock(HolidayService.class);
    private final HolidayApiClient apiClient = mock(HolidayApiClient.class);

    @Test
    void 연도는_KST_기준으로_정한다() {
        // UTC로는 2026-12-31이지만 KST로는 2027-01-01 00:30이다. 서버가 UTC여도 2027년부터 갱신해야 한다
        Clock utcClock = Clock.fixed(Instant.parse("2026-12-31T15:30:00Z"), ZoneOffset.UTC);
        when(apiClient.isConfigured()).thenReturn(true);

        new HolidayScheduler(service, apiClient, utcClock).refresh();

        verify(service).refresh(2027);
        verify(service).refresh(2028);
        verify(service).refresh(2029);
    }

    @Test
    void 한_해가_실패해도_다음_해는_갱신한다() {
        Clock clock = Clock.fixed(Instant.parse("2026-06-01T00:00:00Z"), ZoneOffset.UTC);
        when(apiClient.isConfigured()).thenReturn(true);
        when(service.refresh(2026)).thenThrow(new HolidayApiClient.HolidayApiException("일시 오류"));

        new HolidayScheduler(service, apiClient, clock).refresh();

        verify(service).refresh(2027);
    }

    @Test
    void 키가_없으면_외부_호출_없이_건너뛴다() {
        when(apiClient.isConfigured()).thenReturn(false);

        new HolidayScheduler(service, apiClient, Clock.systemUTC()).refresh();

        verifyNoInteractions(service);
    }
}
