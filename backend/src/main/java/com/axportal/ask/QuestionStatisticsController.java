package com.axportal.ask;

import com.axportal.common.config.TimeConfig;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.AdminGuard;
import com.axportal.common.security.BusinessAccessGuard;
import com.axportal.common.security.UserPrincipal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** F34. 관리자용 사업별 실제 질문 통계. */
@RestController
@RequestMapping("/api/admin/question-statistics")
@RequiredArgsConstructor
public class QuestionStatisticsController {

    private final QuestionStatisticsRepository repository;
    private final AdminGuard adminGuard;
    private final BusinessAccessGuard businessAccessGuard;
    private final PersonalDataDetector personalDataDetector;

    @GetMapping
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Statistics statistics(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam long businessId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        adminGuard.require(principal.userId());
        businessAccessGuard.require(principal.userId(), businessId);
        if (from != null && to != null && from.isAfter(to)) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        OffsetDateTime fromInclusive = startOfDay(from);
        OffsetDateTime toExclusive = endOfDay(to);
        var counts = repository.counts(businessId, fromInclusive, toExclusive);
        var frequentIntents = repository.frequentIntents(businessId, fromInclusive, toExclusive).stream()
                .map(row -> new IntentCount(String.valueOf(row.getIntentId()), row.getName(), row.getQuestions()))
                .toList();
        var frequentUnanswered = repository.frequentUnanswered(businessId, fromInclusive, toExclusive).stream()
                .map(row -> new UnansweredCount(personalDataDetector.mask(row.getQuestion()), row.getQuestions()))
                .toList();

        return new Statistics(counts.getQuestions(), counts.getUnanswered(), counts.getCandidatesShown(),
                counts.getCandidatesSelected(), frequentIntents, frequentUnanswered);
    }

    private OffsetDateTime startOfDay(LocalDate date) {
        return date == null ? null : date.atStartOfDay(TimeConfig.KST).toOffsetDateTime();
    }

    private OffsetDateTime endOfDay(LocalDate date) {
        try {
            return date == null ? null : startOfDay(date.plusDays(1));
        } catch (DateTimeException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }

    public record Statistics(long questions, long unanswered, long candidatesShown,
                             long candidatesSelected, List<IntentCount> frequentIntents,
                             List<UnansweredCount> frequentUnanswered) {
    }

    public record IntentCount(String intentId, String name, long questions) {
    }

    public record UnansweredCount(String question, long questions) {
    }
}
