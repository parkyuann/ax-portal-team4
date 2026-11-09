package com.axportal.user;

import com.axportal.common.security.UserPrincipal;
import com.axportal.user.dto.OrgUnitItemsResponse;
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

    /** AUTH09. 재신청 때 고를 수 있는 조직 목록. */
    @GetMapping("/org-units")
    public OrgUnitItemsResponse selectableOrgUnits(@AuthenticationPrincipal UserPrincipal principal) {
        return signupApplicationService.listSelectableOrgUnits(principal.userId());
    }

    /** AUTH10. 거절된 뒤 다시 신청한다. */
    @PostMapping("/reapply")
    public SignupApplicationResponse reapply(@AuthenticationPrincipal UserPrincipal principal,
                                             @Valid @RequestBody ReapplyRequest request) {
        return signupApplicationService.reapply(principal.userId(), request);
    }
}