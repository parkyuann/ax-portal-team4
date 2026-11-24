package com.axportal.common.audit;

import com.axportal.common.dto.PageResponse;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.AdminGuard;
import com.axportal.common.security.BusinessAccessGuard;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * OPS05 감사 기록 조회. 관리자 전용이다.
 *
 * 기록은 추가만 하고 고치거나 지우는 API가 없다. 여기서도 읽기만 한다.
 * from과 to는 날짜이고 KST 기준으로 그날을 포함한다. 기간을 주지 않으면 거르지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuditLogAdminService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final OffsetDateTime MIN_TIME =
            OffsetDateTime.of(1970, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);
    private static final OffsetDateTime MAX_TIME =
            OffsetDateTime.of(2200, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC);

    private final AuditLogRepository auditLogRepository;
    private final AdminGuard adminGuard;
    private final BusinessAccessGuard businessAccessGuard;

    public PageResponse<AuditLogResponse> list(Long actorId, String businessId, String action,
                                               String targetType, String targetId,
                                               String from, String to, int page, int size) {
        adminGuard.require(actorId);
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }

        Long business = queryId(businessId);
        if (business != null) {
            businessAccessGuard.require(actorId, business);
        }

        LocalDate fromDate = queryDate(from);
        LocalDate toDate = queryDate(to);
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        OffsetDateTime fromAt = fromDate == null
                ? MIN_TIME : fromDate.atStartOfDay(KST).toOffsetDateTime();
        OffsetDateTime toAt = toDate == null
                ? MAX_TIME : toDate.plusDays(1).atStartOfDay(KST).toOffsetDateTime();

        Page<AuditLog> found = auditLogRepository.search(
                business, blankToNull(action), blankToNull(targetType), blankToNull(targetId),
                fromAt, toAt, PageRequest.of(page - 1, size));

        return PageResponse.of(found, found.getContent().stream()
                .map(this::toResponse)
                .toList());
    }

    private AuditLogResponse toResponse(AuditLog log) {
        return new AuditLogResponse(
                String.valueOf(log.getId()),
                idOrNull(log.getBusinessId()),
                log.getAction(),
                log.getTargetType(),
                log.getTargetId(),
                idOrNull(log.getActorId()),
                log.getCreatedAt(),
                AuditChangeMapper.toChanges(log.getChanges()));
    }

    /** 쿼리 파라미터는 형식이 틀리면 400이다(명세 1.3). 주지 않으면 null이다. */
    private Long queryId(String value) {
        String trimmed = blankToNull(value);
        if (trimmed == null) {
            return null;
        }
        try {
            return Long.parseLong(trimmed);
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }

    private LocalDate queryDate(String value) {
        String trimmed = blankToNull(value);
        if (trimmed == null) {
            return null;
        }
        try {
            return LocalDate.parse(trimmed);
        } catch (DateTimeParseException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }

    private String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private String idOrNull(Long id) {
        return id == null ? null : String.valueOf(id);
    }
}
