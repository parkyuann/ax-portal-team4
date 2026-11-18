package com.axportal.knowledge;

import com.axportal.common.dto.PageResponse;
import com.axportal.common.security.UserPrincipal;
import com.axportal.knowledge.dto.ExamplePatchRequest;
import com.axportal.knowledge.dto.ExampleResponse;
import com.axportal.knowledge.dto.ExampleWriteRequest;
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

/**
 * NLP04~NLP06 의도 예시 질문 관리. 관리자 전용이다.
 *
 * 목록과 등록은 의도 아래(/intents/{id}/examples), 수정은 예시 자체(/examples/{id})다.
 * 명세의 경로가 그렇게 나뉘어 있다.
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class IntentExampleAdminController {

    private final IntentExampleAdminService exampleAdminService;

    /** NLP04. */
    @GetMapping("/intents/{intentId}/examples")
    public PageResponse<ExampleResponse> list(@AuthenticationPrincipal UserPrincipal principal,
                                              @PathVariable String intentId,
                                              @RequestParam(defaultValue = "1") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        return exampleAdminService.list(principal.userId(), intentId, page, size);
    }

    /** NLP05. 저장하면 검색에도 반영된다. */
    @PostMapping("/intents/{intentId}/examples")
    @ResponseStatus(HttpStatus.CREATED)
    public ExampleResponse create(@AuthenticationPrincipal UserPrincipal principal,
                                  @PathVariable String intentId,
                                  @Valid @RequestBody ExampleWriteRequest request) {
        return exampleAdminService.create(principal.userId(), intentId, request);
    }

    /** NLP06. 보내지 않은 필드는 그대로 둔다. 내리는 것도 여기서 한다. */
    @PatchMapping("/examples/{exampleId}")
    public ExampleResponse update(@AuthenticationPrincipal UserPrincipal principal,
                                  @PathVariable String exampleId,
                                  @Valid @RequestBody ExamplePatchRequest request) {
        return exampleAdminService.update(principal.userId(), exampleId, request);
    }
}