package com.axportal.common.error;

import lombok.Getter;

import java.util.List;
/**
 * 업무 규칙 위반을 나타내는 예외.
 *
 * 서비스 계층에서 이 예외를 던지면 GlobalExceptionHandler 가
 * API 명세의 오류 형식({error: {code, message, ...}})으로 바꿔 응답한다.
 * 컨트롤러마다 상태 코드와 응답 본문을 만들지 않기 위한 구조
 *
 * HTTP 상태는 ErrorCode 가 들고 있으므로 던지는 쪽은 신경 쓰지 않는다.
 *   throw new ApiException(ErrorCode.USER_INACTIVE);
 */
@Getter
public class ApiException extends RuntimeException {

    /** 입력값 오류일 때 어느 필드가 왜 틀렸는지. 그 외에는 빈 목록. */
    private final ErrorCode errorCode;
    private final List<FieldError> fields;

    public ApiException(ErrorCode errorCode) {
        this(errorCode, List.of());
    }

    public ApiException(ErrorCode errorCode, List<FieldError> fields) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
        this.fields = fields;
    }

    public record FieldError(String field, String code, String message) {}
}