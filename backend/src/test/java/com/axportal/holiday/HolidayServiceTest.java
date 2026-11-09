package com.axportal.holiday;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * 실제 DB(Flyway로 만든 holidays 테이블)에 저장해 중복 처리를 확인한다. 외부 API는 가짜로 바꾼다.
 * 테스트마다 롤백되어 다른 테스트에 데이터가 남지 않는다.
 */
// app.auth.mode는 로그인 기능(PR #24)이 기본값 없이 요구하는 설정이라 미리 넣어 둔다
@SpringBootTest(properties = "app.auth.mode=demo")
@Transactional
class HolidayServiceTest {

    private static final LocalDate MAY_5 = LocalDate.of(2025, 5, 5);

    @MockitoBean
    private HolidayApiClient apiClient;

    @Autowired
    private HolidayService service;

    @Autowired
    private HolidayRepository repository;

    @Test
    void 다시_갱신해도_중복_없이_그대로다() {
        when(apiClient.fetch(2025)).thenReturn(List.of(
                api(LocalDate.of(2025, 1, 1), "1월1일"),
                api(MAY_5, "어린이날")));

        assertThat(service.refresh(2025)).isEqualTo(new HolidayService.RefreshResult(2, 0, 0));
        assertThat(service.refresh(2025)).isEqualTo(new HolidayService.RefreshResult(0, 0, 2));
        assertThat(repository.findByDateBetween(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31))).hasSize(2);
    }

    @Test
    void 같은_날의_공휴일_두_개를_모두_저장한다() {
        when(apiClient.fetch(2025)).thenReturn(List.of(api(MAY_5, "어린이날"), api(MAY_5, "부처님오신날")));

        service.refresh(2025);

        assertThat(repository.findByDateBetween(MAY_5, MAY_5))
                .extracting(Holiday::getName).containsExactlyInAnyOrder("어린이날", "부처님오신날");
    }

    @Test
    void 같은_날의_회사_휴무일이_있어도_공휴일은_따로_저장한다() {
        // 출처가 다르면 다른 쉬는 날이다. 마감을 당긴 사유(공휴일/회사 휴무일)를 구분해야 한다
        repository.save(new Holiday(MAY_5, "어린이날", Holiday.Source.MANUAL));
        when(apiClient.fetch(2025)).thenReturn(List.of(api(MAY_5, "어린이날")));

        assertThat(service.refresh(2025).added()).isEqualTo(1);
        assertThat(repository.findByDateBetween(MAY_5, MAY_5))
                .extracting(Holiday::getSource).containsExactlyInAnyOrder(Holiday.Source.API, Holiday.Source.MANUAL);
    }

    private static Holiday api(LocalDate date, String name) {
        return new Holiday(date, name, Holiday.Source.API);
    }
}
