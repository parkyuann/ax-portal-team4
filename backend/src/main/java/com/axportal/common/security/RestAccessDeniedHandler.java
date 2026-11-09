package com.axportal.common.security;

import com.axportal.common.error.ErrorCode;
import com.axportal.common.error.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.List;
import java.util.UUID;

/** 로그인은 했으나 권한이 없거나, 계정 상태가 막는 요청에 대한 응답 */
@Component
@RequiredArgsConstructor
public class RestAccessDeniedHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;

    @Override
    public void handle(HttpServletRequest request,
                       HttpServletResponse response,
                       AccessDeniedException exception) throws IOException {
        ErrorCode code = resolveCode(exception);
        response.setStatus(code.getStatus().value());
        response.setContentType("application/json;charset=UTF-8");
        objectMapper.writeValue(response.getWriter(),
                ErrorResponse.of(code, List.of(), requestId(request)));
    }

    /**
     * 거부된 이유에 따라 코드를 고른다.
     * CSRF 실패를 FORBIDDEN 으로 보내면 프론트가 권한 문제와 구분하지 못한다.
     */
    private ErrorCode resolveCode(AccessDeniedException exception) {
        if (exception instanceof StatusAccessDeniedException statusException) {
            return statusException.getErrorCode();
        }
        if (exception instanceof CsrfException) {
            return ErrorCode.CSRF_INVALID;
        }
        return ErrorCode.FORBIDDEN;
    }

    private String requestId(HttpServletRequest request) {
        String id = request.getHeader("X-Request-Id");
        return id != null ? id : UUID.randomUUID().toString();
    }
}