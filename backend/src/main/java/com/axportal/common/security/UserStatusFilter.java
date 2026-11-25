package com.axportal.common.security;

import com.axportal.common.error.ErrorCode;
import com.axportal.user.UserRepository;
import com.axportal.user.domain.User;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 요청마다 사용자 상태를 DB에서 확인한다.
 * 세션에 상태를 담아두면 승인이나 비활성화가 다음 로그인까지 반영되지 않으므로,
 * 매번 현재 값을 읽어 판단한다.
 * 읽기 전용 계정의 쓰기 요청도 같은 사용자 조회로 여기서 막는다.
 */
@RequiredArgsConstructor
public class UserStatusFilter extends OncePerRequestFilter {

    /** 승인 대기자와 거절된 사람도 쓸 수 있어야 하는 경로. */
    private static final Set<String> EXEMPT_PATHS = Set.of(
            "/api/auth/config",
            "/api/auth/login",
            "/api/auth/logout",
            "/api/me",
            "/api/me/application",
            "/api/me/application/reapply");

    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS");

    private final UserRepository userRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String path = request.getRequestURI().substring(request.getContextPath().length());

        if (authentication != null
                && authentication.getPrincipal() instanceof UserPrincipal principal
                && !EXEMPT_PATHS.contains(path)) {

            User user = userRepository.findById(principal.userId())
                    .orElseThrow(() -> new StatusAccessDeniedException(ErrorCode.UNAUTHENTICATED));

            switch (user.getStatus()) {
                case PENDING , REJECTED-> throw new StatusAccessDeniedException(ErrorCode.APPROVAL_REQUIRED);
                case INACTIVE -> throw new StatusAccessDeniedException(ErrorCode.USER_INACTIVE);
                case ACTIVE -> { /* 통과 */ }
            }

            if (user.isReadOnly() && isWrite(request) && !isReadOnlyAllowed(path)) {
                throw new StatusAccessDeniedException(ErrorCode.READ_ONLY_ACCOUNT);
            }
        }

        filterChain.doFilter(request, response);
    }

    private static boolean isWrite(HttpServletRequest request) {
        return !SAFE_METHODS.contains(request.getMethod());
    }

    /**
     * 읽기 전용 계정에도 열어 두는 쓰기 경로.
     * 질문하기는 기록이 남지만 검색 기능을 써 볼 수 있어야 해서 연다.
     * 컨텍스트 전환은 세션 상태만 바꾸고 데이터를 바꾸지 않는다.
     */
    private static boolean isReadOnlyAllowed(String path) {
        return path.equals("/api/ask") || path.startsWith("/api/ask/")
                || path.equals("/api/me/context");
    }
}