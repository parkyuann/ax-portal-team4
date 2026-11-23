package com.axportal.knowledge;

import com.axportal.common.dto.PageResponse;
import com.axportal.common.security.UserPrincipal;
import com.axportal.knowledge.dto.QaPatchRequest;
import com.axportal.knowledge.dto.QaResponse;
import com.axportal.knowledge.dto.QaWriteRequest;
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

/** NLP07~NLP09 지식 답변 관리. 관리자 전용이다. */
@RestController
@RequestMapping("/api/admin/qa")
@RequiredArgsConstructor
public class QaAdminController {

    private final QaAdminService qaAdminService;

    /** NLP07. businessId는 필수다. */
    @GetMapping
    public PageResponse<QaResponse> list(@AuthenticationPrincipal UserPrincipal principal,
                                         @RequestParam String businessId,
                                         @RequestParam(required = false) String q,
                                         @RequestParam(defaultValue = "1") int page,
                                         @RequestParam(defaultValue = "20") int size) {
        return qaAdminService.list(principal.userId(), businessId, q, page, size);
    }

    /** NLP08. 저장하면 검색에도 반영된다. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public QaResponse create(@AuthenticationPrincipal UserPrincipal principal,
                             @Valid @RequestBody QaWriteRequest request) {
        return qaAdminService.create(principal.userId(), request);
    }

    /** NLP09. 보내지 않은 필드는 그대로 둔다. 내리는 것도 여기서 한다. */
    @PatchMapping("/{qaId}")
    public QaResponse update(@AuthenticationPrincipal UserPrincipal principal,
                             @PathVariable String qaId,
                             @Valid @RequestBody QaPatchRequest request) {
        return qaAdminService.update(principal.userId(), qaId, request);
    }
}
