package com.axportal.user;

import com.axportal.common.security.UserPrincipal;
import com.axportal.user.dto.SignupApplicationResponse;
import com.axportal.user.dto.UserApproveRequest;
import com.axportal.user.dto.UserRejectRequest;
import com.axportal.user.dto.UserResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    /** USR03. 가입 신청을 승인하고 소속·역할을 지정한다. */
    @PostMapping("/users/{userId}/approve")
    public UserResponse approve(@AuthenticationPrincipal UserPrincipal principal,
                                @PathVariable String userId,
                                @Valid @RequestBody UserApproveRequest request) {
        return userService.approve(principal.userId(), userId, request);
    }

    /** USR05. 가입 신청을 거절한다. 사유를 남기고 재신청할 수 있게 둔다. */
    @PostMapping("/users/{userId}/reject")
    public SignupApplicationResponse reject(@AuthenticationPrincipal UserPrincipal principal,
                                            @PathVariable String userId,
                                            @Valid @RequestBody UserRejectRequest request) {
        return userService.reject(principal.userId(), userId, request);
    }
}