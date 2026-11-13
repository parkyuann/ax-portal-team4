package com.axportal.holiday;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.axportal.common.audit.AuditLogRepository;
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

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Test
    void 다시_갱신해도_중복_없이_그대로다() {
        when(apiClient.fetch(2025)).thenReturn(List.of(
                api(LocalDate.of(2025, 1, 1), "1월1일"),
                api(MAY_5, "어린이날")));

        assertThat(service.refresh(2025)).isEqualTo(new HolidayService.RefreshResult(2, 0, 0, 0, false));
        assertThat(service.refresh(2025)).isEqualTo(new HolidayService.RefreshResult(0, 0, 2, 0, false));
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

    @Test
    void 제공_측에서_빠진_공휴일은_지우고_감사_로그를_남긴다() {
        // 임시공휴일이 취소된 상황. 남은 두 날은 그대로 둔다
        LocalDate temporary = LocalDate.of(2025, 6, 3);
        when(apiClient.fetch(2025)).thenReturn(List.of(
                api(LocalDate.of(2025, 1, 1), "공휴일 1"), api(MAY_5, "공휴일 2"), api(temporary, "임시공휴일")));
        service.refresh(2025);

        when(apiClient.fetch(2025)).thenReturn(List.of(api(LocalDate.of(2025, 1, 1), "공휴일 1"), api(MAY_5, "공휴일 2")));
        assertThat(service.refresh(2025)).isEqualTo(new HolidayService.RefreshResult(0, 0, 2, 1, false));

        assertThat(repository.findByDateBetween(temporary, temporary)).isEmpty();
        assertThat(auditLogRepository.findAll())
                .anyMatch(log -> log.getAction().equals("HOLIDAY_API_REMOVE") && log.getTargetId().equals("2025-06-03"));
    }

    @Test
    void 날짜가_바뀐_공휴일은_예전_날을_지우고_새_날을_추가한다() {
        when(apiClient.fetch(2025)).thenReturn(List.of(api(LocalDate.of(2025, 1, 1), "공휴일 1"), api(MAY_5, "공휴일 2")));
        service.refresh(2025);

        LocalDate moved = LocalDate.of(2025, 5, 6);
        when(apiClient.fetch(2025)).thenReturn(List.of(api(LocalDate.of(2025, 1, 1), "공휴일 1"), api(moved, "공휴일 2")));
        assertThat(service.refresh(2025)).isEqualTo(new HolidayService.RefreshResult(1, 0, 1, 1, false));

        assertThat(repository.findByDateBetween(MAY_5, moved)).extracting(Holiday::getDate).containsExactly(moved);
    }

    @Test
    void 빈_응답이면_기존_공휴일을_지우지_않는다() {
        when(apiClient.fetch(2025)).thenReturn(List.of(api(LocalDate.of(2025, 1, 1), "공휴일 1"), api(MAY_5, "공휴일 2")));
        service.refresh(2025);

        when(apiClient.fetch(2025)).thenReturn(List.of());
        assertThat(service.refresh(2025)).isEqualTo(new HolidayService.RefreshResult(0, 0, 0, 0, true));

        assertThat(repository.findByDateBetween(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31))).hasSize(2);
    }

    @Test
    void 응답이_기존의_절반_미만이면_삭제는_건너뛰고_추가만_한다() {
        // 제공 측이 일부만 응답한 장애로 본다. 새로 생긴 공휴일은 그래도 받는다
        when(apiClient.fetch(2025)).thenReturn(List.of(
                api(LocalDate.of(2025, 1, 1), "공휴일 1"), api(LocalDate.of(2025, 3, 1), "공휴일 2"),
                api(MAY_5, "공휴일 3"), api(LocalDate.of(2025, 6, 6), "공휴일 4"), api(LocalDate.of(2025, 8, 15), "공휴일 5")));
        service.refresh(2025);

        LocalDate added = LocalDate.of(2025, 10, 3);
        when(apiClient.fetch(2025)).thenReturn(List.of(api(LocalDate.of(2025, 1, 1), "공휴일 1"), api(added, "공휴일 6")));
        // 관리자 화면이 "삭제하지 않았다"고 안내할 수 있게 건너뛴 사실을 응답에 담는다
        assertThat(service.refresh(2025)).isEqualTo(new HolidayService.RefreshResult(1, 0, 1, 0, true));

        assertThat(repository.findByDateBetween(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31))).hasSize(6);
    }

    @Test
    void 회사_휴무일은_제공_측_응답에_없어도_지우지_않는다() {
        LocalDate companyDay = LocalDate.of(2025, 11, 20);
        repository.save(new Holiday(companyDay, "회사 휴무일 1", Holiday.Source.MANUAL));
        when(apiClient.fetch(2025)).thenReturn(List.of(api(LocalDate.of(2025, 1, 1), "공휴일 1")));

        assertThat(service.refresh(2025).removed()).isZero();
        assertThat(repository.findByDateBetween(companyDay, companyDay)).hasSize(1);
    }

    private static Holiday api(LocalDate date, String name) {
        return new Holiday(date, name, Holiday.Source.API);
    }
}
