package com.axportal.knowledge;

import com.axportal.common.dto.PageResponse;
import com.axportal.common.security.UserPrincipal;
import com.axportal.knowledge.dto.IntentPatchRequest;
import com.axportal.knowledge.dto.IntentResponse;
import com.axportal.knowledge.dto.IntentWriteRequest;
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

/** NLP01~NLP03 의도 관리. 관리자 전용이다. */
@RestController
@RequestMapping("/api/admin/intents")
@RequiredArgsConstructor
public class IntentAdminController {

    private final IntentAdminService intentAdminService;

    /** NLP01. businessId는 필수다. */
    @GetMapping
    public PageResponse<IntentResponse> list(@AuthenticationPrincipal UserPrincipal principal,
                                             @RequestParam String businessId,
                                             @RequestParam(required = false) String q,
                                             @RequestParam(defaultValue = "1") int page,
                                             @RequestParam(defaultValue = "20") int size) {
        return intentAdminService.list(principal.userId(), businessId, q, page, size);
    }

    /** NLP02. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public IntentResponse create(@AuthenticationPrincipal UserPrincipal principal,
                                 @Valid @RequestBody IntentWriteRequest request) {
        return intentAdminService.create(principal.userId(), request);
    }

    /** NLP03. 보내지 않은 필드는 그대로 둔다. 내리는 것도 여기서 한다. */
    @PatchMapping("/{intentId}")
    public IntentResponse update(@AuthenticationPrincipal UserPrincipal principal,
                                 @PathVariable String intentId,
                                 @Valid @RequestBody IntentPatchRequest request) {
        return intentAdminService.update(principal.userId(), intentId, request);
    }
}