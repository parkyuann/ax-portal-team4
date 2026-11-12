package com.axportal.common.security;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.user.UserRoleRepository;
import com.axportal.user.domain.UserRole;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 전역 관리자 판정. 여러 서비스가 같은 규칙을 쓰므로 한곳에 둔다.
 *
 * 판정이 두 벌로 나뉘면 규칙이 바뀔 때 한쪽만 고쳐져서
 * 화면마다 권한이 엇갈린다. 그 종류의 버그는 찾기 어렵다.
 */
@Component
@RequiredArgsConstructor
public class AdminGuard {

    private final UserRoleRepository userRoleRepository;

    @Transactional(readOnly = true)
    public boolean isGlobalAdmin(Long userId) {
        return userRoleRepository.findByUserId(userId).stream()
                .anyMatch(UserRole::isGlobalAdmin);
    }

    public void require(Long userId) {
        if (!isGlobalAdmin(userId)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
    }
}
