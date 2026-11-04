package com.axportal.common.security;

import com.axportal.common.error.ErrorCode;
import lombok.Getter;
import org.springframework.security.access.AccessDeniedException;

/**
 * 계정 상태 때문에 거부됐을 때 쓴다.
 * 어떤 상태인지 오류 코드로 들고 가서, 핸들러가 그대로 응답에 쓴다.
 */
@Getter
public class StatusAccessDeniedException extends AccessDeniedException {

    private final ErrorCode errorCode;

    public StatusAccessDeniedException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }
}