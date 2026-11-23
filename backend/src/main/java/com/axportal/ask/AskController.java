package com.axportal.ask;

import com.axportal.ask.dto.AskRequest;
import com.axportal.ask.dto.AskResult;
import com.axportal.ask.dto.AskSelectionRequest;
import com.axportal.ask.dto.NoAnswerResponse;
import com.axportal.common.security.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * ASK01~ASK03 물어보기. 로그인한 활성 사용자가 쓴다.
 *
 * 선택과 "답 없음"은 질문한 본인만 부를 수 있다.
 */
@RestController
@RequestMapping("/api/ask")
@RequiredArgsConstructor
public class AskController {

    private final AskService askService;

    /** ASK01. */
    @PostMapping
    public AskResult ask(@AuthenticationPrincipal UserPrincipal principal,
                         @Valid @RequestBody AskRequest request) {
        return askService.ask(principal.userId(), request);
    }

    /** ASK02. 후보 중 하나를 골라 그 답을 받는다. */
    @PostMapping("/{logId}/selection")
    public AskResult select(@AuthenticationPrincipal UserPrincipal principal,
                            @PathVariable String logId,
                            @Valid @RequestBody AskSelectionRequest request) {
        return askService.select(principal.userId(), logId, request);
    }

    /** ASK03. 원하는 답이 없다고 알린다. 되풀이해도 같은 결과다. */
    @PostMapping("/{logId}/no-answer")
    public NoAnswerResponse noAnswer(@AuthenticationPrincipal UserPrincipal principal,
                                     @PathVariable String logId) {
        return askService.noAnswer(principal.userId(), logId);
    }
}