package com.axportal.integration;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.ServicePrincipal;
import com.axportal.task.DeadlineBounds;
import com.axportal.task.DeadlineBoundsProvider;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * INT01 과정 하나의 할 일 요약, INT02 사업의 과정별 요약 목록(명세 F25). 서비스 토큰 전용이다
 * (인증과 호출 기록은 ServiceTokenFilter).
 *
 * 건수와 날짜만 낸다. 사람 이름·메모는 넣지 않는다. 마감 없는 상시 업무는 담당자 홈(HOM01)과
 * 같이 건수에서 뺀다(운영 측 답변 2026-10-30 4번: 상시 업무는 진행률에서 제외).
 * 기한 지남·임박 경계는 화면과 같은 DeadlineBoundsProvider를 쓴다.
 *
 * INT01과 INT02는 summariesOf 하나로 요약을 만든다. 집계 기준이 갈라지지 않게 하려는 것이다.
 * 요약은 과정 수와 관계없이 건수 집계와 다음 마감 조회 각 한 번으로 읽는다.
 *
 * INT02는 lastActivityAt 오름차순 (lastActivityAt, id) 커서로 읽는다. lastActivityAt은 저장
 * 컬럼이 아니라 계산 값이라 같은 식(LAST_ACTIVITY_SQL)을 두 API가 함께 쓴다. limit 기본값은
 * 명세에 없어 20으로 둔다.
 */
@RestController
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class IntegrationController {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final int DEFAULT_LIMIT = 20;
    private static final int MAX_LIMIT = 100;

    /** 과정·할 일 변경과 완료·취소·확인 이력의 최신 시각(명세 IntegrationSummary). 별칭 c는 courses. */
    private static final String LAST_ACTIVITY_SQL = """
            greatest(c.updated_at,
                     (SELECT max(updated_at) FROM tasks WHERE course_id = c.id),
                     (SELECT max(created_at) FROM completion_logs WHERE course_id = c.id))""";

    private static final RowMapper<CourseRow> COURSE_ROW = (rs, row) -> new CourseRow(
            rs.getLong("id"), rs.getString("external_key"),
            rs.getObject("last_activity_at", OffsetDateTime.class));

    private final JdbcTemplate jdbc;
    private final DeadlineBoundsProvider boundsProvider;

    public record NextDue(String title, LocalDate dueDate, LocalDate rawDate, String shiftReason) {
    }

    public record IntegrationSummary(String externalKey, int total, int done, int overdue, int dueSoon,
                                     int awaitingReview, NextDue nextDue, OffsetDateTime lastActivityAt) {
    }

    public record IntegrationSummaryPage(List<IntegrationSummary> items, String nextCursor,
                                         OffsetDateTime asOf) {
    }

    private record CourseRow(Long id, String externalKey, OffsetDateTime lastActivityAt) {
    }

    private record CountRow(long courseId, int total, int done, int overdue, int dueSoon,
                            int awaitingReview) {
    }

    private record Cursor(OffsetDateTime at, Long id) {
    }

    @GetMapping("/api/integration/courses/{externalKey}/summary")
    public IntegrationSummary summary(@AuthenticationPrincipal ServicePrincipal principal,
                                      @PathVariable String externalKey,
                                      @RequestParam String businessId) {
        Long business = queryId(businessId);
        // 허용 사업을 먼저 본다. 남의 사업에 그 과정이 있는지 404로 알려 주지 않는다
        principal.requireBusiness(business);

        CourseRow course = jdbc.query("SELECT c.id, c.external_key, " + LAST_ACTIVITY_SQL
                        + " AS last_activity_at FROM courses c"
                        + " WHERE c.business_id = ? AND c.external_key = ? AND c.archived_at IS NULL",
                COURSE_ROW, business, externalKey)
                .stream().findFirst().orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));

        return summariesOf(List.of(course), boundsProvider.current()).get(0);
    }

    @GetMapping("/api/integration/courses/summary")
    public IntegrationSummaryPage list(@AuthenticationPrincipal ServicePrincipal principal,
                                       @RequestParam String businessId,
                                       @RequestParam(required = false) String from,
                                       @RequestParam(required = false) String cursor,
                                       @RequestParam(required = false) String limit) {
        Long business = queryId(businessId);
        principal.requireBusiness(business);
        // 조회 중에 바뀐 건이 다음 from에서 빠지지 않게 읽기 전에 찍는다
        OffsetDateTime asOf = OffsetDateTime.now(KST);

        OffsetDateTime fromAt = from == null ? null : parseTime(from);
        Cursor after = cursor == null ? null : decodeCursor(cursor);
        int size = limit == null ? DEFAULT_LIMIT : parseLimit(limit);

        List<Object> args = new ArrayList<>();
        StringBuilder sql = new StringBuilder("SELECT id, external_key, last_activity_at FROM ("
                + " SELECT c.id, c.external_key, " + LAST_ACTIVITY_SQL + " AS last_activity_at"
                + " FROM courses c WHERE c.business_id = ? AND c.archived_at IS NULL) a WHERE true");
        args.add(business);
        if (fromAt != null) {
            sql.append(" AND a.last_activity_at >= ?");
            args.add(fromAt);
        }
        if (after != null) {
            sql.append(" AND (a.last_activity_at, a.id) > (?, ?)");
            args.add(after.at());
            args.add(after.id());
        }
        sql.append(" ORDER BY a.last_activity_at, a.id LIMIT ?");
        // 한 건 더 읽어 다음 쪽이 있는지 본다
        args.add(size + 1);

        List<CourseRow> rows = jdbc.query(sql.toString(), COURSE_ROW, args.toArray());
        boolean hasMore = rows.size() > size;
        List<CourseRow> page = hasMore ? rows.subList(0, size) : rows;
        String nextCursor = hasMore ? encodeCursor(page.get(page.size() - 1)) : null;

        return new IntegrationSummaryPage(summariesOf(page, boundsProvider.current()), nextCursor, asOf);
    }

    /** 과정 여러 개의 요약을 한 번에 만든다. 결과 순서는 rows 순서와 같다. */
    private List<IntegrationSummary> summariesOf(List<CourseRow> rows, DeadlineBounds bounds) {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<Long> ids = rows.stream().map(CourseRow::id).toList();
        String in = String.join(",", Collections.nCopies(ids.size(), "?"));

        List<Object> countArgs = new ArrayList<>();
        countArgs.add(bounds.today());
        countArgs.add(bounds.today());
        countArgs.add(bounds.dueSoonUntil());
        countArgs.addAll(ids);
        Map<Long, CountRow> counts = jdbc.query("""
                SELECT t.course_id,
                       count(*) AS total,
                       count(*) FILTER (WHERE t.status = 'DONE') AS done,
                       count(*) FILTER (WHERE t.completed_at IS NULL AND t.due_date < ?) AS overdue,
                       count(*) FILTER (WHERE t.completed_at IS NULL
                                          AND t.due_date >= ? AND t.due_date <= ?) AS due_soon,
                       count(*) FILTER (WHERE t.status = 'DONE' AND t.needs_review
                                          AND t.reviewed_at IS NULL) AS awaiting_review
                  FROM tasks t
                 WHERE t.due_date IS NOT NULL AND t.course_id IN (%s)
                 GROUP BY t.course_id
                """.formatted(in), (rs, row) -> new CountRow(rs.getLong("course_id"), rs.getInt("total"),
                        rs.getInt("done"), rs.getInt("overdue"), rs.getInt("due_soon"),
                        rs.getInt("awaiting_review")), countArgs.toArray())
                .stream().collect(Collectors.toMap(CountRow::courseId, c -> c));

        // 미완료이고 마감 있는 가장 빠른 항목. 이미 지난 것도 포함한다(명세 IntegrationSummary)
        Map<Long, NextDue> dues = jdbc.query("""
                SELECT DISTINCT ON (course_id) course_id, title, due_date, raw_date,
                       array_to_string(shift_reasons, ',') AS reasons
                  FROM tasks
                 WHERE completed_at IS NULL AND due_date IS NOT NULL AND course_id IN (%s)
                 ORDER BY course_id, due_date, id
                """.formatted(in), (rs, row) -> Map.entry(rs.getLong("course_id"),
                        new NextDue(rs.getString("title"),
                                rs.getObject("due_date", LocalDate.class),
                                rs.getObject("raw_date", LocalDate.class), rs.getString("reasons"))),
                ids.toArray())
                .stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

        return rows.stream().map(r -> {
            CountRow c = counts.get(r.id());
            return new IntegrationSummary(r.externalKey(),
                    c == null ? 0 : c.total(), c == null ? 0 : c.done(),
                    c == null ? 0 : c.overdue(), c == null ? 0 : c.dueSoon(),
                    c == null ? 0 : c.awaitingReview(), dues.get(r.id()),
                    r.lastActivityAt().atZoneSameInstant(KST).toOffsetDateTime());
        }).toList();
    }

    private Long queryId(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }

    private OffsetDateTime parseTime(String value) {
        try {
            // 쿼리 문자열의 +는 공백으로 읽히므로 오프셋의 +를 되돌린다
            return OffsetDateTime.parse(value.trim().replace(' ', '+'));
        } catch (DateTimeParseException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }

    private int parseLimit(String value) {
        int size;
        try {
            size = Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        if (size < 1 || size > MAX_LIMIT) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        return size;
    }

    private String encodeCursor(CourseRow row) {
        String raw = row.lastActivityAt().toInstant() + "|" + row.id();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private Cursor decodeCursor(String value) {
        try {
            String raw = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
            int bar = raw.indexOf('|');
            Instant at = Instant.parse(raw.substring(0, bar));
            return new Cursor(at.atOffset(ZoneOffset.UTC), Long.parseLong(raw.substring(bar + 1)));
        } catch (IllegalArgumentException | DateTimeParseException | IndexOutOfBoundsException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }
}
