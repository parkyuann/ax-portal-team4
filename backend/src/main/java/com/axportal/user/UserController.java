package com.axportal.user;

import com.axportal.common.dto.PageResponse;
import com.axportal.common.security.UserPrincipal;
import com.axportal.user.domain.UserStatus;
import com.axportal.user.dto.AdminUserUpdateRequest;
import com.axportal.user.dto.SignupApplicationResponse;
import com.axportal.user.dto.UserApproveRequest;
import com.axportal.user.dto.UserRejectRequest;
import com.axportal.user.dto.UserResponse;
import com.axportal.user.dto.UserSearchQuery;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    /**
     * USR01. 권한 범위 안의 사용자 목록.
     * 관리자 화면과 리더 승인 화면이 함께 쓴다.
     */
    @GetMapping("/users")
    public PageResponse<UserResponse> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String orgUnitId,
            @RequestParam(required = false) String areaId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return userService.search(
                principal.userId(),
                new UserSearchQuery(status, q, orgUnitId, areaId),
                page,
                size);
    }

    /**
     * USR02. 사용자 한 명의 상세.
     * 목록과 같은 범위로 검사하며 범위 밖은 404다.
     */
    @GetMapping("/users/{userId}")
    public UserResponse detail(@AuthenticationPrincipal UserPrincipal principal,
                               @PathVariable String userId) {
        return userService.get(principal.userId(), userId);
    }

    /** USR03. 가입 신청을 승인하고 역할을 지정한다. */
    @PostMapping("/users/{userId}/approve")
    public UserResponse approve(@AuthenticationPrincipal UserPrincipal principal,
                                @PathVariable String userId,
                                @Valid @RequestBody UserApproveRequest request) {
        return userService.approve(principal.userId(), userId, request);
    }

    /**
     * USR04. 관리자가 승인된 사용자의 상태·소속·영역·역할을 고친다.
     * 보내지 않은 필드는 그대로 둔다.
     */
    @PatchMapping("/admin/users/{userId}")
    public UserResponse updateByAdmin(@AuthenticationPrincipal UserPrincipal principal,
                                      @PathVariable String userId,
                                      @Valid @RequestBody AdminUserUpdateRequest request) {
        return userService.updateByAdmin(principal.userId(), userId, request);
    }

    /** USR05. 가입 신청을 거절한다. 사유를 남기고 재신청할 수 있게 둔다. */
    @PostMapping("/users/{userId}/reject")
    public SignupApplicationResponse reject(@AuthenticationPrincipal UserPrincipal principal,
                                            @PathVariable String userId,
                                            @Valid @RequestBody UserRejectRequest request) {
        return userService.reject(principal.userId(), userId, request);
    }
}