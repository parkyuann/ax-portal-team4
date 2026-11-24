package com.axportal.integration;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.ServicePrincipal;
import com.axportal.task.DeadlineBounds;
import com.axportal.task.DeadlineBoundsProvider;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * INT01 과정 하나의 할 일 요약(명세 F25). 서비스 토큰 전용이다(인증은 ServiceTokenFilter).
 *
 * 건수와 날짜만 낸다. 사람 이름·메모는 넣지 않는다. 마감 없는 상시 업무는 담당자 홈(HOM01)과
 * 같이 건수에서 뺀다(운영 측 답변 2026-10-30 4번: 상시 업무는 진행률에서 제외).
 * 기한 지남·임박 경계는 화면과 같은 DeadlineBoundsProvider를 쓴다.
 */
@RestController
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class IntegrationController {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final JdbcTemplate jdbc;
    private final DeadlineBoundsProvider boundsProvider;

    public record NextDue(String title, LocalDate dueDate, LocalDate rawDate, String shiftReason) {
    }

    public record IntegrationSummary(String externalKey, int total, int done, int overdue, int dueSoon,
                                     int awaitingReview, NextDue nextDue, OffsetDateTime lastActivityAt) {
    }

    @GetMapping("/api/integration/courses/{externalKey}/summary")
    public IntegrationSummary summary(@AuthenticationPrincipal ServicePrincipal principal,
                                      @PathVariable String externalKey,
                                      @RequestParam String businessId) {
        Long business = queryId(businessId);
        // 허용 사업을 먼저 본다. 남의 사업에 그 과정이 있는지 404로 알려 주지 않는다
        principal.requireBusiness(business);

        Long courseId = jdbc.query("""
                SELECT id FROM courses
                 WHERE business_id = ? AND external_key = ? AND archived_at IS NULL
                """, (rs, row) -> rs.getLong(1), business, externalKey)
                .stream().findFirst().orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));

        DeadlineBounds bounds = boundsProvider.current();
        IntegrationSummary counts = jdbc.queryForObject("""
                SELECT count(*) AS total,
                       count(*) FILTER (WHERE t.status = 'DONE') AS done,
                       count(*) FILTER (WHERE t.completed_at IS NULL AND t.due_date < ?) AS overdue,
                       count(*) FILTER (WHERE t.completed_at IS NULL
                                          AND t.due_date >= ? AND t.due_date <= ?) AS due_soon,
                       count(*) FILTER (WHERE t.status = 'DONE' AND t.needs_review
                                          AND t.reviewed_at IS NULL) AS awaiting_review
                  FROM tasks t
                 WHERE t.course_id = ? AND t.due_date IS NOT NULL
                """, (rs, row) -> new IntegrationSummary(externalKey, rs.getInt("total"), rs.getInt("done"),
                        rs.getInt("overdue"), rs.getInt("due_soon"), rs.getInt("awaiting_review"), null, null),
                bounds.today(), bounds.today(), bounds.dueSoonUntil(), courseId);

        // 미완료이고 마감 있는 가장 빠른 항목. 이미 지난 것도 포함한다(명세 IntegrationSummary)
        NextDue nextDue = jdbc.query("""
                SELECT title, due_date, raw_date, array_to_string(shift_reasons, ',') AS reasons
                  FROM tasks
                 WHERE course_id = ? AND completed_at IS NULL AND due_date IS NOT NULL
                 ORDER BY due_date, id
                 LIMIT 1
                """, (rs, row) -> new NextDue(rs.getString("title"),
                        rs.getObject("due_date", LocalDate.class), rs.getObject("raw_date", LocalDate.class),
                        rs.getString("reasons")), courseId).stream().findFirst().orElse(null);

        // 저장 컬럼이 없어 과정·할 일 변경과 완료·취소·확인 이력의 최신 시각으로 계산한다(명세)
        OffsetDateTime lastActivityAt = jdbc.queryForObject("""
                SELECT greatest(c.updated_at,
                                (SELECT max(updated_at) FROM tasks WHERE course_id = c.id),
                                (SELECT max(created_at) FROM completion_logs WHERE course_id = c.id))
                  FROM courses c WHERE c.id = ?
                """, OffsetDateTime.class, courseId);

        return new IntegrationSummary(externalKey, counts.total(), counts.done(), counts.overdue(),
                counts.dueSoon(), counts.awaitingReview(), nextDue,
                lastActivityAt.atZoneSameInstant(KST).toOffsetDateTime());
    }

    private Long queryId(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }
}
