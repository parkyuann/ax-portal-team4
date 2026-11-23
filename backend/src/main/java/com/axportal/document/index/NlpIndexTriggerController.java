package com.axportal.document.index;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.AdminGuard;
import com.axportal.common.security.UserPrincipal;
import com.axportal.document.index.dto.IndexAccepted;
import com.axportal.document.index.dto.IndexRequest;
import com.axportal.document.index.dto.JobStatus;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * NLP 연동 확인용 임시 엔드포인트.
 *
 * 명세에 없는 경로다. app.nlp.manual-trigger=true일 때만 등록되며
 * 기본값은 false라 운영에서는 등록되지 않는다.
 * 스케줄러가 붙으면 지운다.
 *
 * 경로가 /api/admin으로 시작하지만 SecurityConfig는 anyRequest().authenticated()
 * 만 걸어 접두사로 관리자를 가려내지 않는다. 그래서 여기서 직접 검사한다.
 */
@RestController
@RequestMapping("/api/admin/nlp")
@ConditionalOnProperty(name = "app.nlp.manual-trigger", havingValue = "true")
@RequiredArgsConstructor
public class NlpIndexTriggerController {

    private final NlpIndexClient nlpIndexClient;
    private final AdminGuard adminGuard;

    @PostMapping("/index")
    public IndexAccepted index(@AuthenticationPrincipal UserPrincipal principal,
                               @Valid @RequestBody IndexRequest request) {
        adminGuard.require(principal.userId());
        return nlpIndexClient.requestIndex(request);
    }

    @GetMapping("/jobs/{jobId}")
    public JobStatus job(@AuthenticationPrincipal UserPrincipal principal,
                         @PathVariable String jobId) {
        adminGuard.require(principal.userId());
        // 없는 작업에 200과 빈 본문을 주면 호출한 쪽이 성공으로 읽는다
        return nlpIndexClient.getJobStatus(jobId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }
}