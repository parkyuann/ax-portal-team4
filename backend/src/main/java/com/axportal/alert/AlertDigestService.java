package com.axportal.alert;

import com.axportal.holiday.HolidayRepository;
import com.axportal.task.schedule.DueDateCalculator;
import com.axportal.task.schedule.Holidays;
import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;

/**
 * 마감 알림 하루 목록을 받는 사람별로 만들어 보낸다(#113, CL06).
 *
 * 받는 사람과 내용은 운영 측 답변(2026-11-16)을 따른다.
 *   담당자: 본인 할 일의 지남·임박·7일 안 마감
 *   리더: 범위 안의 지남·임박. 과정별 건수 요약 + 마감 가까운 순 10건
 *   관리자: 항목 없이 담당자별 지남·임박 건수
 * 임박은 명세의 "해당일 1회"가 아니라 매일 보낸다(운영 측 "고려 중", 이슈 #113에 근거).
 *
 * 중복은 alerts 유일 키 (할 일, 단계, 받는 사람, 날짜)가 막는다. 보내기 전에 먼저 기록하고
 * 새로 들어간 줄만 메시지에 싣는다. 같은 날 두 번 돌거나 도중에 꺼졌다 켜져도 두 번 가지 않는다.
 * 기록한 뒤 보내기 전에 꺼지면 그날 그 몫은 빠진다(SKIPPED로 남음). 두 번 보내는 쪽보다 낫다고 봤다.
 */
@Service
public class AlertDigestService {

    private static final Logger log = LoggerFactory.getLogger(AlertDigestService.class);
    private static final int WITHIN_DAYS = 7;
    private static final int LEADER_ITEMS = 10;
    // ponytail: 담당자 한 명의 목록 상한. 메신저 글자 수 제한(Discord 2000자) 안에 들기 위한 값이다
    private static final int ASSIGNEE_ITEMS = 20;
    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("M/d");

    enum Stage {
        OVERDUE("기한 지남"), DUE_SOON("마감 임박"), WITHIN_7_DAYS("7일 안 마감");

        final String label;

        Stage(String label) {
            this.label = label;
        }
    }

    /** 알림 대상이 될 수 있는 열린 할 일 한 건. 담당자는 여럿일 수 있다. */
    record Item(Long taskId, String title, String course, Long orgUnitId, Long areaId,
                LocalDate dueDate, Stage stage, List<Person> assignees) {
    }

    record Person(Long id, String name) {
    }

    /** 관리자 집계에서 담당자 없는 할 일을 세는 자리. DB의 사용자 id는 1부터라 0과 겹치지 않는다. */
    private static final Person UNASSIGNED = new Person(0L, "미배정");

    /**
     * 리더 역할 하나. 조직 리더는 그 조직의 할 일 전부, 영역 리더는 조직과 상관없이 맡은 영역의 할 일을 받는다
     * (운영 측 답변 2026-11-16 "지정 영역의 할 일만", 2026-11-04 "다른 조직의 자기 영역도 본다").
     */
    private record LeaderRole(Person person, Long scopeOrgUnitId, Long scopeAreaId) {

        boolean covers(Item item) {
            // DB 제약은 LEADER + GLOBAL(범위 컬럼 모두 비어 있음)을 막지 않는다.
            // 화면(CourseScopeResolver)처럼 범위 없음으로 보고 건너뛴다. 여기서 터지면 그날 발송 전체가 멈춘다
            if (scopeOrgUnitId != null) {
                return scopeOrgUnitId.equals(item.orgUnitId());
            }
            return scopeAreaId != null && scopeAreaId.equals(item.areaId());
        }
    }

    private final JdbcTemplate jdbc;
    private final HolidayRepository holidayRepository;
    private final WebhookSender sender;
    private final int dueSoonDays;

    public AlertDigestService(JdbcTemplate jdbc, HolidayRepository holidayRepository, WebhookSender sender,
                              @Value("${app.task.due-soon-days:3}") int dueSoonDays) {
        this.jdbc = jdbc;
        this.holidayRepository = holidayRepository;
        this.sender = sender;
        this.dueSoonDays = dueSoonDays;
    }

    /**
     * 한 사람이 받을 내용. 역할이 여럿이면 섹션을 모아 한 통으로 보낸다(수신자별 하루 1통).
     * 역할마다 따로 보내면 두 번째 글을 만들 때 첫 글이 이미 기록한 할 일이 빠져 건수가 틀린다.
     */
    private record Sections(List<Item> mine, List<Item> scope, List<Item> all) {

        static Sections empty() {
            return new Sections(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        }

        List<Item> union() {
            List<Item> union = new ArrayList<>(mine);
            scope.stream().filter(item -> !union.contains(item)).forEach(union::add);
            all.stream().filter(item -> !union.contains(item)).forEach(union::add);
            return union;
        }
    }

    /** 오늘 몫을 보낸다. 보낸 메시지 수를 돌려준다(실패는 세지 않음). */
    public int send(LocalDate today) {
        List<Item> items = openItems(today);
        // 리더와 관리자는 지남·임박만 받는다
        List<Item> urgent = items.stream().filter(item -> item.stage() != Stage.WITHIN_7_DAYS).toList();

        Map<Person, Sections> byRecipient = new LinkedHashMap<>();
        for (Item item : items) {
            for (Person assignee : item.assignees()) {
                byRecipient.computeIfAbsent(assignee, key -> Sections.empty()).mine().add(item);
            }
        }
        for (LeaderRole role : leaderRoles()) {
            List<Item> scope = byRecipient.computeIfAbsent(role.person(), key -> Sections.empty()).scope();
            urgent.stream().filter(role::covers).filter(item -> !scope.contains(item)).forEach(scope::add);
        }
        for (Person admin : admins()) {
            byRecipient.computeIfAbsent(admin, key -> Sections.empty()).all().addAll(urgent);
        }

        int sentCount = 0;
        for (Map.Entry<Person, Sections> entry : byRecipient.entrySet()) {
            sentCount += deliver(entry.getKey(), entry.getValue(), today);
        }
        return sentCount;
    }

    // =====================================================
    // 보내기와 기록
    // =====================================================

    private int deliver(Person recipient, Sections sections, LocalDate today) {
        String channel = sender.format().name();
        List<Item> claimed = sections.union().stream()
                .filter(item -> claim(item, recipient, today, channel)).toList();
        if (claimed.isEmpty()) {
            return 0;
        }
        try {
            sender.send(message(recipient, today, sections.mine().stream().filter(claimed::contains).toList(),
                    sections.scope().stream().filter(claimed::contains).toList(),
                    sections.all().stream().filter(claimed::contains).toList()));
        } catch (RuntimeException e) {
            // 주소 형식 오류(IllegalArgumentException)처럼 RestClientException이 아닌 예외도 여기서 막아야
            // 다른 받는 사람에게 계속 보낸다. 예외 메시지에는 웹훅 주소(토큰 포함)가 들어갈 수 있어
            // 상태 코드나 종류만 남긴다
            String reason = e instanceof HttpStatusCodeException status
                    ? "HTTP " + status.getStatusCode().value()
                    : e.getClass().getSimpleName();
            log.warn("마감 알림 전송 실패 recipientId={} reason={}", recipient.id(), reason);
            mark(claimed, recipient, today, "FAILED", reason);
            return 0;
        }
        // 보낸 뒤의 DB 오류를 "전송 실패"로 잘못 적지 않게 try 밖에 둔다
        mark(claimed, recipient, today, "SENT", null);
        return 1;
    }

    /** 먼저 기록한다. 이미 있으면 0건이라 이번 메시지에서 뺀다. */
    private boolean claim(Item item, Person recipient, LocalDate today, String channel) {
        return jdbc.update("""
                INSERT INTO alerts (task_id, stage, recipient_id, alert_date, channel, result)
                VALUES (?, ?, ?, ?, ?, 'SKIPPED')
                ON CONFLICT ON CONSTRAINT uq_alerts_dedupe DO NOTHING
                """, item.taskId(), item.stage().name(), recipient.id(), Date.valueOf(today), channel) == 1;
    }

    private void mark(List<Item> items, Person recipient, LocalDate today, String result, String error) {
        for (Item item : items) {
            jdbc.update("""
                    UPDATE alerts SET result = ?, error_message = ?, sent_at = %s
                     WHERE task_id = ? AND stage = ? AND recipient_id = ? AND alert_date = ?
                    """.formatted("SENT".equals(result) ? "now()" : "NULL"), result, error, item.taskId(), item.stage().name(), recipient.id(),
                    Date.valueOf(today));
        }
    }

    // =====================================================
    // 읽기
    // =====================================================

    /**
     * 7일 안까지의 열린 할 일. 완료·상시 업무(마감 없음)·보관 과정·폐쇄 조직은 뺀다.
     * ponytail: 대상 할 일을 한 번에 메모리로 읽는다. 열린 근접 마감 건만이라 수백 건 수준이다
     */
    private List<Item> openItems(LocalDate today) {
        LocalDate dueSoonUntil = dueSoonUntil(today);
        LocalDate within7Days = today.plusDays(WITHIN_DAYS);
        // 임박 경계는 영업일로 센다. 연휴가 길거나 N이 크면 7일보다 멀어지므로 둘 중 먼 날까지 읽는다
        LocalDate until = dueSoonUntil.isAfter(within7Days) ? dueSoonUntil : within7Days;

        Map<Long, Item> byTask = new LinkedHashMap<>();
        jdbc.query("""
                SELECT t.id, t.title, c.name AS course, c.org_unit_id, t.area_id, t.due_date,
                       u.id AS user_id, u.name AS user_name
                  FROM tasks t
                  JOIN courses c ON c.id = t.course_id AND c.archived_at IS NULL
                  JOIN org_units o ON o.id = c.org_unit_id AND o.is_public = false
                  LEFT JOIN task_assignees ta ON ta.task_id = t.id
                  LEFT JOIN users u ON u.id = ta.user_id AND u.status = 'ACTIVE'
                 WHERE t.status = 'TODO' AND t.due_date IS NOT NULL AND t.due_date <= ?
                 ORDER BY t.due_date, t.id, u.id
                """, (RowCallbackHandler) rs -> {
                    LocalDate due = rs.getDate("due_date").toLocalDate();
                    String title = rs.getString("title");
                    String course = rs.getString("course");
                    long orgUnitId = rs.getLong("org_unit_id");
                    long areaId = rs.getLong("area_id");
                    Item item = byTask.computeIfAbsent(rs.getLong("id"), id -> new Item(id, title, course,
                            orgUnitId, areaId, due, stageOf(due, today, dueSoonUntil), new ArrayList<>()));
                    long userId = rs.getLong("user_id");
                    if (!rs.wasNull()) {
                        item.assignees().add(new Person(userId, rs.getString("user_name")));
                    }
                }, Date.valueOf(until));
        return List.copyOf(byTask.values());
    }

    private LocalDate dueSoonUntil(LocalDate today) {
        // 화면(TaskQueryService)과 같은 경계다. 임박 N을 영업일로 세려면 그 구간의 쉬는 날이 필요하다
        LocalDate until = today.plusDays(Math.max(30L, dueSoonDays * 3L));
        Holidays holidays = Holidays.from(holidayRepository.findByDateBetween(today, until));
        return DueDateCalculator.businessDaysAfter(today, dueSoonDays, holidays);
    }

    private static Stage stageOf(LocalDate due, LocalDate today, LocalDate dueSoonUntil) {
        if (due.isBefore(today)) {
            return Stage.OVERDUE;
        }
        return due.isAfter(dueSoonUntil) ? Stage.WITHIN_7_DAYS : Stage.DUE_SOON;
    }

    private List<LeaderRole> leaderRoles() {
        return jdbc.query("""
                SELECT u.id, u.name, r.scope_org_unit_id, r.scope_area_id
                  FROM user_roles r JOIN users u ON u.id = r.user_id
                 WHERE r.role = 'LEADER' AND u.status = 'ACTIVE'
                 ORDER BY u.id, r.id
                """, (rs, row) -> new LeaderRole(new Person(rs.getLong("id"), rs.getString("name")),
                (Long) rs.getObject("scope_org_unit_id"), (Long) rs.getObject("scope_area_id")));
    }

    private List<Person> admins() {
        return jdbc.query("""
                SELECT DISTINCT u.id, u.name
                  FROM user_roles r JOIN users u ON u.id = r.user_id
                 WHERE r.role = 'ADMIN' AND u.status = 'ACTIVE'
                 ORDER BY u.id
                """, (rs, row) -> new Person(rs.getLong("id"), rs.getString("name")));
    }

    // =====================================================
    // 메시지
    // =====================================================

    private static String message(Person recipient, LocalDate today,
                                  List<Item> mine, List<Item> scope, List<Item> all) {
        StringBuilder text = new StringBuilder("[마감 알림] " + recipient.name() + " 님 · " + today);
        if (!mine.isEmpty()) {
            text.append("\n\n[내 할 일]").append(assigneeSection(mine));
        }
        if (!scope.isEmpty()) {
            text.append("\n\n[담당 범위]").append(leaderSection(scope));
        }
        if (!all.isEmpty()) {
            text.append("\n\n[담당자별 건수]").append(adminSection(all));
        }
        return text.toString();
    }

    private static String line(Item item) {
        return "- " + item.course() + " · " + item.title() + " (" + MD.format(item.dueDate()) + " 마감)";
    }

    private static String assigneeSection(List<Item> items) {
        StringBuilder text = new StringBuilder();
        int shown = 0;
        for (Stage stage : Stage.values()) {
            List<Item> ofStage = items.stream().filter(item -> item.stage() == stage).toList();
            if (ofStage.isEmpty()) {
                continue;
            }
            text.append("\n").append(stage.label).append(" ").append(ofStage.size()).append("건");
            for (Item item : ofStage) {
                if (shown++ < ASSIGNEE_ITEMS) {
                    text.append("\n").append(line(item));
                }
            }
        }
        if (shown > ASSIGNEE_ITEMS) {
            text.append("\n외 ").append(shown - ASSIGNEE_ITEMS).append("건은 포털에서 확인하세요.");
        }
        return text.toString();
    }

    private static String leaderSection(List<Item> items) {
        StringBuilder text = new StringBuilder("\n").append(counts(items));

        // 과정별 건수. 과정 이름 순으로 늘 같은 순서가 되게 한다
        Map<String, List<Item>> byCourse = new TreeMap<>();
        items.forEach(item -> byCourse.computeIfAbsent(item.course(), key -> new ArrayList<>()).add(item));
        text.append("\n과정별");
        byCourse.forEach((course, ofCourse) -> text.append("\n- ").append(course).append(": ").append(counts(ofCourse)));

        text.append("\n마감 가까운 순");
        items.stream()
                .sorted(Comparator.comparing(Item::dueDate).thenComparing(Item::taskId))
                .limit(LEADER_ITEMS)
                .forEach(item -> text.append("\n").append(line(item)));
        return text.toString();
    }

    /**
     * 운영 측 답변: 관리자에게는 항목 없이 담당자별 건수만 보낸다.
     * 사람(id)별로 세고 이름은 표시에만 쓴다. 이름으로 묶으면 동명이인의 건수가 합쳐진다.
     * 담당자가 모두 비활성인 할 일도 받을 사람이 없으므로 "미배정"으로 센다.
     */
    private static String adminSection(List<Item> items) {
        Map<Person, int[]> byAssignee = new TreeMap<>(Comparator.comparing(Person::name).thenComparing(Person::id));
        for (Item item : items) {
            List<Person> people = item.assignees().isEmpty() ? List.of(UNASSIGNED) : item.assignees();
            for (Person person : people) {
                byAssignee.computeIfAbsent(person, key -> new int[2])[item.stage() == Stage.OVERDUE ? 0 : 1]++;
            }
        }
        StringBuilder text = new StringBuilder();
        byAssignee.forEach((person, count) -> text.append("\n- ").append(person.name())
                .append(": 지남 ").append(count[0]).append("건 · 임박 ").append(count[1]).append("건"));
        return text.toString();
    }

    private static String counts(List<Item> items) {
        long overdue = items.stream().filter(item -> item.stage() == Stage.OVERDUE).count();
        return Stage.OVERDUE.label + " " + overdue + "건 · " + Stage.DUE_SOON.label + " "
                + (items.size() - overdue) + "건";
    }
}
