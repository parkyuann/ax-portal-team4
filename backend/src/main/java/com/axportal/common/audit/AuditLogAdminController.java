package com.axportal.common.audit;

import com.axportal.common.dto.PageResponse;
import com.axportal.common.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** OPS05 감사 기록 조회. 관리자 전용이다. 수정과 삭제 API는 없다. */
@RestController
@RequestMapping("/api/admin/audit-logs")
@RequiredArgsConstructor
public class AuditLogAdminController {

    private final AuditLogAdminService auditLogAdminService;

    /** 최신순이다. from과 to는 YYYY-MM-DD이고 그날을 포함한다. */
    @GetMapping
    public PageResponse<AuditLogResponse> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) String businessId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) String targetId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return auditLogAdminService.list(principal.userId(), businessId, action, targetType,
                targetId, from, to, page, size);
    }
}
