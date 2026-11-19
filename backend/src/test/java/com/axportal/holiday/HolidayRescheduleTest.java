package com.axportal.holiday;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;

/**
 * 쉬는 날이 바뀌면 미완료 할 일 마감을 다시 잡는다(#36, 질의응답 25번 "자동 재계산").
 *
 * 2026-12-16(수) 마감인 할 일 하나로 확인한다. 그날이 쉬는 날이 되면 12/15(화)로 당겨지고,
 * 다시 영업일이 되면 원래 날짜로 돌아와야 한다. 외부 공휴일 API만 가짜로 바꾼다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@Sql("/permission-fixture.sql")
@Transactional
class HolidayRescheduleTest {

    private static final LocalDate DUE = LocalDate.of(2026, 12, 16);
    private static final LocalDate PULLED = LocalDate.of(2026, 12, 15);

    @MockitoBean HolidayApiClient apiClient;
    @Autowired HolidayService service;
    @Autowired JdbcTemplate jdbc;

    @Test
    void 회사_휴무일을_추가하면_그날_마감이_직전_영업일로_당겨진다() {
        Long task = insertTask(DUE);

        service.addManual(admin(), DUE, "휴무일 1");

        assertThat(due(task)).isEqualTo(PULLED);
        assertThat(reasons(task)).isEqualTo("{COMPANY_HOLIDAY}");
        // 원래 날짜는 그대로 둔다. 휴무일을 지웠을 때 되돌아갈 기준이다
        assertThat(jdbc.queryForObject("SELECT raw_date FROM tasks WHERE id = ?", LocalDate.class, task))
                .isEqualTo(DUE);
    }

    @Test
    void 휴무일을_지우면_원래_날짜로_돌아온다() {
        Long task = insertTask(DUE);
        Holiday holiday = service.addManual(admin(), DUE, "휴무일 1");
        assertThat(due(task)).isEqualTo(PULLED);

        service.deleteManual(admin(), holiday.getId());

        assertThat(due(task)).isEqualTo(DUE);
        assertThat(reasons(task)).isEqualTo("{}");
    }

    @Test
    void 완료한_할_일은_그대로_둔다() {
        Long task = insertTask(DUE);
        jdbc.update("UPDATE tasks SET status = 'DONE', completed_by = ?, completed_at = now() WHERE id = ?",
                admin(), task);

        service.addManual(admin(), DUE, "휴무일 1");

        assertThat(due(task)).isEqualTo(DUE);
    }

    @Test
    void 공휴일_갱신으로_생긴_공휴일도_반영한다() {
        Long task = insertTask(DUE);
        when(apiClient.fetch(2026)).thenReturn(List.of(new Holiday(DUE, "공휴일 1", Holiday.Source.API)));

        service.refresh(2026);

        assertThat(due(task)).isEqualTo(PULLED);
        assertThat(reasons(task)).isEqualTo("{PUBLIC_HOLIDAY}");
    }

    @Test
    void 공휴일_갱신에서_빠진_공휴일은_원래_날짜로_돌린다() {
        // 임시공휴일이 취소된 상황. 남은 공휴일이 있어야 대량 삭제 방지(응답이 기존의 절반 미만)에 걸리지 않는다
        Long task = insertTask(DUE);
        Holiday kept = new Holiday(LocalDate.of(2026, 12, 25), "공휴일 2", Holiday.Source.API);
        when(apiClient.fetch(2026)).thenReturn(List.of(new Holiday(DUE, "공휴일 1", Holiday.Source.API), kept));
        service.refresh(2026);
        assertThat(due(task)).isEqualTo(PULLED);

        when(apiClient.fetch(2026)).thenReturn(List.of(kept));
        service.refresh(2026);

        assertThat(due(task)).isEqualTo(DUE);
        assertThat(reasons(task)).isEqualTo("{}");
    }

    @Test
    void 바뀐_건수를_감사_로그에_남긴다() {
        // 나중에 "이 마감이 왜 바뀌었냐"에 답하려면 쉬는 날 변경과 재계산 건수가 같이 있어야 한다
        insertTask(DUE);

        service.addManual(admin(), DUE, "휴무일 1");

        assertThat(jdbc.queryForObject("""
                SELECT changes ->> 'changed' FROM audit_logs
                 WHERE action = 'HOLIDAY_CREATE' AND target_id = ?
                """, String.class, DUE.toString())).isEqualTo("1");
    }

    // =====================================================
    // 거들기
    // =====================================================

    private Long admin() {
        return jdbc.queryForObject("SELECT id FROM users WHERE email = 't-admin@example.com'", Long.class);
    }

    private LocalDate due(Long task) {
        return jdbc.queryForObject("SELECT due_date FROM tasks WHERE id = ?", LocalDate.class, task);
    }

    private String reasons(Long task) {
        return jdbc.queryForObject("SELECT shift_reasons::text FROM tasks WHERE id = ?", String.class, task);
    }

    private Long idOf(String table, String code) {
        return jdbc.queryForObject("SELECT id FROM " + table + " WHERE code = ?", Long.class, code);
    }

    private Long insertTask(LocalDate due) {
        jdbc.update("""
                INSERT INTO courses (business_id, external_key, name, start_date, end_date,
                                     capacity, length_type, org_unit_id)
                VALUES (?, 'C-1', '예시 과정 1', ?, ?, 30, 'LONG', ?)
                ON CONFLICT DO NOTHING
                """,
                idOf("businesses", "TBIZ"), Date.valueOf(due.minusMonths(1)), Date.valueOf(due.plusMonths(1)),
                idOf("org_units", "TORG1"));
        Long course = jdbc.queryForObject("SELECT id FROM courses WHERE external_key = 'C-1'", Long.class);
        return jdbc.queryForObject("""
                INSERT INTO tasks (business_id, course_id, area_id, title, needs_review, cycle_no,
                                   base_date, offset_days, raw_date, due_date, shift_reasons, status, base_type)
                VALUES (?, ?, ?, '업무 1', false, 0, ?, 0, ?, ?, '{}', 'TODO', 'START')
                RETURNING id
                """, Long.class,
                idOf("businesses", "TBIZ"), course, idOf("areas", "TAREA1"),
                Date.valueOf(due), Date.valueOf(due), Date.valueOf(due));
    }
}
