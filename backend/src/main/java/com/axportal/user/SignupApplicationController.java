package com.axportal.user;

import com.axportal.common.security.UserPrincipal;
import com.axportal.user.dto.ReapplyRequest;
import com.axportal.user.dto.SignupApplicationResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/me/application")
@RequiredArgsConstructor
public class SignupApplicationController {

    private final SignupApplicationService signupApplicationService;

    /** AUTH08. 본인의 최신 가입 신청. 캐시 금지 헤더는 Spring Security가 붙인다. */
    @GetMapping
    public SignupApplicationResponse myApplication(@AuthenticationPrincipal UserPrincipal principal) {
        return signupApplicationService.getMyApplication(principal.userId());
    }

    /**
     * AUTH10. 거절된 뒤 다시 신청한다.
     * 조직·영역을 받지 않는다. AUTH09 조직 선택 목록은 폐기했다.
     */
    @PostMapping("/reapply")
    public SignupApplicationResponse reapply(@AuthenticationPrincipal UserPrincipal principal,
                                             @Valid @RequestBody ReapplyRequest request) {
        return signupApplicationService.reapply(principal.userId(), request);
    }
}