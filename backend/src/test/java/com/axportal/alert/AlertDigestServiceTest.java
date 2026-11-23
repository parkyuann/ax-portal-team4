package com.axportal.alert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;

/**
 * 받는 사람별 하루 목록(#113).
 *
 * 메신저만 가짜로 바꾸고 할 일·역할·중복 기록은 실제 DB로 확인한다.
 * 기준일은 2026-11-18(수)로 고정한다. 임박 3영업일이면 11/23(월)까지, 7일 안은 11/25까지다.
 *
 * 픽스처: t-active(테스트활성1) 조직 1 담당자, t-lead1 조직 1 리더, t-lead2 조직 2 리더,
 * t-arealead 조직 1 소속 영역 1 리더, t-admin 관리자, t-pending1 승인 대기(비활성).
 */
@SpringBootTest(properties = {"app.auth.mode=demo", "app.task.due-soon-days=3"})
@Sql("/permission-fixture.sql")
@Transactional
class AlertDigestServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 18);
    private static final LocalDate OVERDUE = LocalDate.of(2026, 11, 17);
    private static final LocalDate DUE_SOON = LocalDate.of(2026, 11, 20);
    private static final LocalDate WITHIN_7 = LocalDate.of(2026, 11, 24);
    private static final LocalDate FAR = LocalDate.of(2026, 11, 26);

    @Autowired AlertDigestService service;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean WebhookSender sender;

    private final List<String> sent = new ArrayList<>();

    @BeforeEach
    void captureMessages() {
        when(sender.format()).thenReturn(WebhookSender.Format.DISCORD);
        doAnswer(call -> sent.add(call.getArgument(0))).when(sender).send(anyString());
    }

    // =====================================================
    // 담당자
    // =====================================================

    @Test
    void 담당자는_지남_임박_7일_안_마감을_받는다() {
        Long course = insertCourse("C-1", "TORG1");
        assign(insertTask(course, "업무 지남", OVERDUE, "TAREA1"), "t-active@example.com");
        assign(insertTask(course, "업무 임박", DUE_SOON, "TAREA1"), "t-active@example.com");
        assign(insertTask(course, "업무 7일 안", WITHIN_7, "TAREA1"), "t-active@example.com");

        service.send(TODAY);

        assertThat(messageFor("테스트활성1"))
                .contains("기한 지남", "업무 지남", "마감 임박", "업무 임박", "7일 안 마감", "업무 7일 안");
    }

    @Test
    void 완료_상시_먼_마감_보관_과정_폐쇄_조직의_할_일은_빠진다() {
        Long course = insertCourse("C-1", "TORG1");
        assign(insertTask(course, "업무 지남", OVERDUE, "TAREA1"), "t-active@example.com");
        Long done = insertTask(course, "업무 완료", OVERDUE, "TAREA1");
        assign(done, "t-active@example.com");
        jdbc.update("UPDATE tasks SET status = 'DONE', completed_by = ?, completed_at = now() WHERE id = ?",
                userId("t-active@example.com"), done);
        assign(insertTask(course, "업무 상시", null, "TAREA1"), "t-active@example.com");
        assign(insertTask(course, "업무 먼 마감", FAR, "TAREA1"), "t-active@example.com");

        Long archived = insertCourse("C-2", "TORG1");
        assign(insertTask(archived, "업무 보관 과정", OVERDUE, "TAREA1"), "t-active@example.com");
        jdbc.update("UPDATE courses SET archived_at = now(), archived_by = ? WHERE id = ?",
                userId("t-admin@example.com"), archived);

        Long closed = insertCourse("C-3", "TORG2");
        jdbc.update("UPDATE org_units SET is_public = true WHERE code = 'TORG2'");
        assign(insertTask(closed, "업무 폐쇄 조직", OVERDUE, "TAREA1"), "t-active@example.com");

        service.send(TODAY);

        assertThat(messageFor("테스트활성1")).contains("업무 지남")
                .doesNotContain("업무 완료", "업무 상시", "업무 먼 마감", "업무 보관 과정", "업무 폐쇄 조직");
    }

    @Test
    void 비활성_사용자에게는_보내지_않는다() {
        Long course = insertCourse("C-1", "TORG1");
        assign(insertTask(course, "업무 지남", OVERDUE, "TAREA1"), "t-pending1@example.com");

        service.send(TODAY);

        assertThat(sent).noneMatch(message -> message.contains("테스트대기1"));
    }

    @Test
    void 연휴로_임박_경계가_7일을_넘어도_임박으로_받는다() {
        // 11/19~11/27 평일이 모두 쉬는 날이면 3영업일 뒤는 12월로 넘어가 "오늘 + 7일"(11/25)보다 멀다
        for (LocalDate day = TODAY.plusDays(1); !day.isAfter(LocalDate.of(2026, 11, 27)); day = day.plusDays(1)) {
            jdbc.update("INSERT INTO holidays (holiday_date, name, source) VALUES (?, '휴일 1', 'MANUAL')",
                    Date.valueOf(day));
        }
        Long course = insertCourse("C-1", "TORG1");
        assign(insertTask(course, "업무 연휴 뒤", LocalDate.of(2026, 11, 30), "TAREA1"), "t-active@example.com");

        service.send(TODAY);

        assertThat(messageFor("테스트활성1")).contains("마감 임박 1건", "업무 연휴 뒤");
    }

    // =====================================================
    // 중복
    // =====================================================

    @Test
    void 같은_날_다시_돌려도_다시_보내지_않는다() {
        Long course = insertCourse("C-1", "TORG1");
        assign(insertTask(course, "업무 지남", OVERDUE, "TAREA1"), "t-active@example.com");

        service.send(TODAY);
        int first = sent.size();
        service.send(TODAY);

        assertThat(first).isPositive();
        assertThat(sent).hasSize(first);
        // 기록은 (할 일, 단계, 받는 사람, 날짜)마다 한 줄이다
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM alerts
                 WHERE recipient_id = ? AND alert_date = ? AND result = 'SENT'
                """, Integer.class, userId("t-active@example.com"), Date.valueOf(TODAY))).isEqualTo(1);
    }

    @Test
    void 지남은_다음_날_다시_보낸다() {
        Long course = insertCourse("C-1", "TORG1");
        assign(insertTask(course, "업무 지남", OVERDUE, "TAREA1"), "t-active@example.com");

        service.send(TODAY);
        service.send(TODAY.plusDays(1));

        // 관리자 메시지 본문에도 담당자 이름이 나오므로 받는 사람(첫 줄)으로 센다
        assertThat(sent).filteredOn(message -> message.startsWith("[마감 알림] 테스트활성1 님")).hasSize(2);
    }

    // =====================================================
    // 리더
    // =====================================================

    @Test
    void 조직_리더는_자기_조직의_지남과_임박만_받는다() {
        Long org1 = insertCourse("C-1", "TORG1");
        assign(insertTask(org1, "조직1 지남", OVERDUE, "TAREA1"), "t-active@example.com");
        assign(insertTask(org1, "조직1 7일 안", WITHIN_7, "TAREA1"), "t-active@example.com");
        Long org2 = insertCourse("C-2", "TORG2");
        insertTask(org2, "조직2 지남", OVERDUE, "TAREA1");

        service.send(TODAY);

        assertThat(messageFor("테스트리더1")).contains("조직1 지남")
                .doesNotContain("조직1 7일 안", "조직2 지남");
        assertThat(messageFor("테스트리더2")).contains("조직2 지남").doesNotContain("조직1 지남");
    }

    @Test
    void 영역_리더는_조직과_상관없이_맡은_영역만_받는다() {
        // 운영 측 답변: 영역 리더는 지정 영역의 할 일만(11/16), 다른 조직의 자기 영역도 본다(11/4)
        Long org1 = insertCourse("C-1", "TORG1");
        insertTask(org1, "조직1 영역1 지남", OVERDUE, "TAREA1");
        insertTask(org1, "조직1 영역2 지남", OVERDUE, "TAREA2");
        Long org2 = insertCourse("C-2", "TORG2");
        insertTask(org2, "조직2 영역1 지남", OVERDUE, "TAREA1");

        service.send(TODAY);

        assertThat(messageFor("테스트영역리더")).contains("조직1 영역1 지남", "조직2 영역1 지남")
                .doesNotContain("조직1 영역2 지남");
    }

    @Test
    void 리더_항목은_과정별_건수와_마감_가까운_순_10건이다() {
        Long course = insertCourse("C-1", "TORG1");
        for (int i = 1; i <= 12; i++) {
            insertTask(course, "업무 %02d".formatted(i), OVERDUE.minusDays(13 - i), "TAREA1");
        }

        service.send(TODAY);

        String message = messageFor("테스트리더1");
        assertThat(message).contains("예시 과정 C-1", "기한 지남 12건");
        // 가장 오래 지난 1번부터 10번까지만 싣는다
        assertThat(message).contains("업무 01", "업무 10").doesNotContain("업무 11", "업무 12");
        assertThat(message.indexOf("업무 01")).isLessThan(message.indexOf("업무 10"));
    }

    @Test
    void 담당자이면서_리더인_사람은_한_통에_둘_다_받는다() {
        Long course = insertCourse("C-1", "TORG1");
        assign(insertTask(course, "리더 본인 업무", OVERDUE, "TAREA1"), "t-lead1@example.com");

        service.send(TODAY);

        // 수신자별 하루 1통이다. 역할마다 따로 보내면 두 번째 글에서 이미 기록된 할 일이 빠져 건수도 틀린다
        assertThat(sent).filteredOn(message -> message.startsWith("[마감 알림] 테스트리더1 님")).singleElement()
                .satisfies(message -> assertThat(message)
                        .contains("내 할 일", "담당 범위", "기한 지남 1건 · 마감 임박 0건")
                        .containsSubsequence("내 할 일", "리더 본인 업무", "담당 범위", "리더 본인 업무"));
    }

    @Test
    void 범위가_없는_리더_역할이_있어도_발송은_계속된다() {
        // DB 제약은 LEADER + GLOBAL(범위 컬럼 모두 비어 있음)을 막지 않는다. 화면처럼 범위 없음으로 본다
        jdbc.update("INSERT INTO user_roles (user_id, role, scope_type) VALUES (?, 'LEADER', 'GLOBAL')",
                userId("t-active@example.com"));
        Long course = insertCourse("C-1", "TORG1");
        assign(insertTask(course, "업무 지남", OVERDUE, "TAREA1"), "t-active@example.com");

        service.send(TODAY);

        assertThat(messageFor("테스트활성1")).contains("업무 지남").doesNotContain("[담당 범위]");
        assertThat(messageFor("테스트리더1")).contains("업무 지남");
    }

    // =====================================================
    // 관리자
    // =====================================================

    @Test
    void 관리자는_항목_없이_담당자별_건수만_받는다() {
        Long course = insertCourse("C-1", "TORG1");
        assign(insertTask(course, "업무 지남 1", OVERDUE, "TAREA1"), "t-active@example.com");
        assign(insertTask(course, "업무 지남 2", OVERDUE, "TAREA1"), "t-active@example.com");
        assign(insertTask(course, "업무 임박", DUE_SOON, "TAREA1"), "t-active@example.com");
        insertTask(course, "업무 미배정", OVERDUE, "TAREA1");

        service.send(TODAY);

        assertThat(messageFor("테스트관리자"))
                .contains("테스트활성1: 지남 2건 · 임박 1건", "미배정: 지남 1건 · 임박 0건")
                .doesNotContain("업무 지남 1", "업무 임박", "업무 미배정");
    }

    @Test
    void 관리자_건수는_이름이_같아도_사람별로_센다() {
        jdbc.update("UPDATE users SET name = '테스트활성1' WHERE email = 't-lead2@example.com'");
        Long course = insertCourse("C-1", "TORG1");
        assign(insertTask(course, "업무 지남 1", OVERDUE, "TAREA1"), "t-active@example.com");
        assign(insertTask(course, "업무 지남 2", OVERDUE, "TAREA1"), "t-lead2@example.com");

        service.send(TODAY);

        assertThat(messageFor("테스트관리자").lines().filter("- 테스트활성1: 지남 1건 · 임박 0건"::equals)).hasSize(2);
    }

    // =====================================================
    // 실패
    // =====================================================

    @Test
    void 전송이_실패해도_다른_사람에게는_보내고_실패를_기록한다() {
        Long course = insertCourse("C-1", "TORG1");
        assign(insertTask(course, "업무 지남", OVERDUE, "TAREA1"), "t-active@example.com");
        doThrow(new RestClientException("boom")).when(sender).send(contains("테스트활성1"));

        service.send(TODAY);

        assertThat(sent).anyMatch(message -> message.contains("테스트리더1"));
        assertThat(jdbc.queryForObject("""
                SELECT result FROM alerts WHERE recipient_id = ? AND alert_date = ?
                """, String.class, userId("t-active@example.com"), Date.valueOf(TODAY))).isEqualTo("FAILED");
    }

    @Test
    void 예상하지_못한_예외도_실패로_기록하고_다른_사람에게는_보낸다() {
        // 웹훅 주소 형식 오류는 RestClientException이 아니다. 예외 메시지(주소)는 기록하지 않는다
        Long course = insertCourse("C-1", "TORG1");
        assign(insertTask(course, "업무 지남", OVERDUE, "TAREA1"), "t-active@example.com");
        doThrow(new IllegalArgumentException("https://example.test/secret")).when(sender).send(contains("테스트활성1"));

        service.send(TODAY);

        assertThat(sent).anyMatch(message -> message.contains("테스트리더1"));
        assertThat(jdbc.queryForObject("""
                SELECT result || ' ' || error_message FROM alerts WHERE recipient_id = ? AND alert_date = ?
                """, String.class, userId("t-active@example.com"), Date.valueOf(TODAY)))
                .isEqualTo("FAILED IllegalArgumentException");
    }

    // =====================================================
    // 거들기
    // =====================================================

    private String messageFor(String name) {
        // 받는 사람 이름은 첫 줄에만 있다
        return sent.stream()
                .filter(message -> message.lines().findFirst().orElse("").contains(name))
                .findFirst()
                .orElseThrow(() -> new AssertionError(name + "에게 간 메시지가 없다. 보낸 것: " + sent));
    }

    private Long idOf(String table, String code) {
        return jdbc.queryForObject("SELECT id FROM " + table + " WHERE code = ?", Long.class, code);
    }

    private Long userId(String email) {
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private Long insertCourse(String externalKey, String orgCode) {
        jdbc.update("""
                INSERT INTO courses (business_id, external_key, name, start_date, end_date,
                                     capacity, length_type, org_unit_id)
                VALUES (?, ?, ?, ?, ?, 30, 'LONG', ?)
                """,
                idOf("businesses", "TBIZ"), externalKey, "예시 과정 " + externalKey,
                Date.valueOf(TODAY.minusMonths(1)), Date.valueOf(TODAY.plusMonths(1)),
                idOf("org_units", orgCode));
        return jdbc.queryForObject("SELECT id FROM courses WHERE external_key = ?", Long.class, externalKey);
    }

    private Long insertTask(Long courseId, String title, LocalDate dueDate, String areaCode) {
        Date due = dueDate == null ? null : Date.valueOf(dueDate);
        jdbc.update("""
                INSERT INTO tasks (business_id, course_id, area_id, title, needs_review, cycle_no,
                                   base_date, offset_days, raw_date, due_date, shift_reasons, status, base_type)
                VALUES (?, ?, ?, ?, false, 0, ?, 0, ?, ?, '{}', 'TODO', ?)
                """,
                idOf("businesses", "TBIZ"), courseId, idOf("areas", areaCode), title,
                due, due, due, dueDate == null ? "ALWAYS" : "START");
        return jdbc.queryForObject("SELECT id FROM tasks WHERE course_id = ? AND title = ?",
                Long.class, courseId, title);
    }

    private void assign(Long taskId, String email) {
        jdbc.update("INSERT INTO task_assignees (task_id, user_id) VALUES (?, ?)", taskId, userId(email));
    }
}
