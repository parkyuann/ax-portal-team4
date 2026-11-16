package com.axportal.common.security;

import com.axportal.common.error.ErrorCode;
import com.axportal.common.error.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.List;
import java.util.UUID;

/**
 * 로그인하지 않은 요청에 대한 응답.
 * Security 필터는 DispatcherServlet 앞에서 끝나므로 GlobalExceptionHandler 가 닿지 않는다.
 * 기본 동작은 로그인 페이지로 보내거나 본문 없는 401 을 주기 때문에 직접 JSON 으로 쓴다.
 */
@Component
@RequiredArgsConstructor
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ObjectMapper objectMapper;

    @Override
    public void commence(HttpServletRequest request,
                         HttpServletResponse response,
                         AuthenticationException exception) throws IOException {
        // 세션 쿠키를 보냈는데 그 세션이 없으면 로그인했다가 만료된 것이다(#71).
        // 유휴 4시간(Tomcat이 지움), 최대 12시간(SessionMaxAgeFilter가 지움),
        // 백엔드 재시작(세션이 메모리에만 있음)이 모두 여기에 해당한다
        boolean expired = request.getRequestedSessionId() != null
                && !request.isRequestedSessionIdValid();
        ErrorCode code = expired ? ErrorCode.SESSION_EXPIRED : ErrorCode.UNAUTHENTICATED;
        response.setStatus(code.getStatus().value());
        response.setContentType("application/json;charset=UTF-8");
        objectMapper.writeValue(response.getWriter(),
                ErrorResponse.of(code, List.of(), requestId(request)));
    }

    private String requestId(HttpServletRequest request) {
        String id = request.getHeader("X-Request-Id");
        return id != null ? id : UUID.randomUUID().toString();
    }
}