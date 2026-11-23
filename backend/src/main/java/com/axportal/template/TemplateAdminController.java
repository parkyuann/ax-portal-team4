package com.axportal.template;

import com.axportal.common.dto.PageResponse;
import com.axportal.common.security.UserPrincipal;
import com.axportal.template.dto.TaskTemplateResponse;
import com.axportal.template.dto.TemplatePatchRequest;
import com.axportal.template.dto.TemplateWriteRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** TPL01~TPL04. 할 일 템플릿 관리. 관리자 전용이다. */
@RestController
@RequestMapping("/api/admin/templates")
@RequiredArgsConstructor
public class TemplateAdminController {

    private final TemplateAdminService templateAdminService;

    /** TPL01. businessId는 필수다. */
    @GetMapping
    public PageResponse<TaskTemplateResponse> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam String businessId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return templateAdminService.list(principal.userId(), businessId, q, active, page, size);
    }

    /** TPL02. 수정 폼 초기값. */
    @GetMapping("/{templateId}")
    public TaskTemplateResponse get(@AuthenticationPrincipal UserPrincipal principal,
                                    @PathVariable String templateId) {
        return templateAdminService.get(principal.userId(), templateId);
    }

    /** TPL03. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TaskTemplateResponse create(@AuthenticationPrincipal UserPrincipal principal,
                                       @Valid @RequestBody TemplateWriteRequest request) {
        return templateAdminService.create(principal.userId(), request);
    }

    /** TPL04. 보내지 않은 필드는 그대로 둔다. */
    @PatchMapping("/{templateId}")
    public TaskTemplateResponse patch(@AuthenticationPrincipal UserPrincipal principal,
                                      @PathVariable String templateId,
                                      @Valid @RequestBody TemplatePatchRequest request) {
        return templateAdminService.patch(principal.userId(), templateId, request);
    }
}
