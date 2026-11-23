package com.axportal.holiday;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.axportal.alert.WebhookSender;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

class HolidaySchedulerTest {

    // KST로 2026-06-01 09:00
    private static final Clock JUNE_1 = Clock.fixed(Instant.parse("2026-06-01T00:00:00Z"), ZoneOffset.UTC);

    private final HolidayService service = mock(HolidayService.class);
    private final HolidayApiClient apiClient = mock(HolidayApiClient.class);
    private final WebhookSender sender = mock(WebhookSender.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);

    private HolidayScheduler scheduler(Clock clock) {
        return new HolidayScheduler(service, apiClient, sender, jdbc, clock);
    }

    @Test
    void 연도는_KST_기준으로_정한다() {
        // UTC로는 2026-12-31이지만 KST로는 2027-01-01 00:30이다. 서버가 UTC여도 2027년부터 갱신해야 한다
        Clock utcClock = Clock.fixed(Instant.parse("2026-12-31T15:30:00Z"), ZoneOffset.UTC);
        when(apiClient.isConfigured()).thenReturn(true);

        scheduler(utcClock).refresh();

        verify(service).refresh(2027);
        verify(service).refresh(2028);
        verify(service).refresh(2029);
    }

    @Test
    void 한_해가_실패해도_다음_해는_갱신한다() {
        when(apiClient.isConfigured()).thenReturn(true);
        when(service.refresh(2026)).thenThrow(new HolidayApiClient.HolidayApiException("일시 오류"));

        scheduler(JUNE_1).refresh();

        verify(service).refresh(2027);
    }

    @Test
    void 키가_없으면_외부_호출_없이_건너뛴다() {
        when(apiClient.isConfigured()).thenReturn(false);

        scheduler(Clock.systemUTC()).refresh();

        verifyNoInteractions(service, sender, jdbc);
    }

    @Test
    void 모두_성공하면_마지막_성공일을_KST로_기록하고_알리지_않는다() {
        when(apiClient.isConfigured()).thenReturn(true);
        when(sender.isConfigured()).thenReturn(true);
        when(service.refresh(anyInt())).thenReturn(new HolidayService.RefreshResult(0, 0, 0, 0, false));

        scheduler(JUNE_1).refresh();

        verify(jdbc).update(anyString(), eq(HolidayScheduler.LAST_SUCCESS_KEY), eq("2026-06-01"));
        verify(sender, never()).send(anyString());
    }

    @Test
    void 실패하면_마지막_성공일을_넣어_메신저로_알리고_성공일은_그대로_둔다() {
        when(apiClient.isConfigured()).thenReturn(true);
        when(sender.isConfigured()).thenReturn(true);
        when(service.refresh(2027)).thenThrow(new HolidayApiClient.HolidayApiException("키 만료"));
        when(jdbc.queryForList(anyString(), eq(String.class), eq(HolidayScheduler.LAST_SUCCESS_KEY)))
                .thenReturn(List.of("2026-05-30"));

        scheduler(JUNE_1).refresh();

        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(sender).send(text.capture());
        assertThat(text.getValue()).contains("[공휴일 갱신 실패]", "2027", "마지막 성공: 2026-05-30");
        verify(jdbc, never()).update(anyString(), eq(HolidayScheduler.LAST_SUCCESS_KEY), anyString());
    }

    @Test
    void 성공한_적이_없으면_없음으로_알린다() {
        when(apiClient.isConfigured()).thenReturn(true);
        when(sender.isConfigured()).thenReturn(true);
        when(service.refresh(2026)).thenThrow(new HolidayApiClient.HolidayApiException("키 오류"));
        when(jdbc.queryForList(anyString(), eq(String.class), eq(HolidayScheduler.LAST_SUCCESS_KEY)))
                .thenReturn(List.of());

        scheduler(JUNE_1).refresh();

        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(sender).send(text.capture());
        assertThat(text.getValue()).contains("마지막 성공: 없음");
    }

    @Test
    void 웹훅이_비어_있으면_보내지_않는다() {
        when(apiClient.isConfigured()).thenReturn(true);
        when(sender.isConfigured()).thenReturn(false);
        when(service.refresh(2026)).thenThrow(new HolidayApiClient.HolidayApiException("일시 오류"));

        scheduler(JUNE_1).refresh();

        verify(sender, never()).send(anyString());
    }

    @Test
    void 알림_전송이_실패해도_예외를_밖으로_던지지_않는다() {
        // 서비스 시작 때(ApplicationReadyEvent)도 도므로, 메신저 장애가 기동을 막으면 안 된다
        when(apiClient.isConfigured()).thenReturn(true);
        when(sender.isConfigured()).thenReturn(true);
        when(service.refresh(2026)).thenThrow(new HolidayApiClient.HolidayApiException("일시 오류"));
        when(jdbc.queryForList(anyString(), eq(String.class), eq(HolidayScheduler.LAST_SUCCESS_KEY)))
                .thenReturn(List.of());
        doThrow(new IllegalStateException("메신저 장애")).when(sender).send(anyString());

        scheduler(JUNE_1).refresh();

        verify(service).refresh(2028);
    }
}
