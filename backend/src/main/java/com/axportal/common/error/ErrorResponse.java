package com.axportal.common.error;

import java.util.List;

/** API 명세 1.3의 오류 응답 형식.
 * 성공 응답은 DTO 그대로 내보내기, 오류만 error로 감싸서 내보내기
 */
public record ErrorResponse(Detail error) {

    public record Detail(
            String code,
            String message,
            List<ApiException.FieldError> fields,
            String requestId,
            boolean retryable
    ) {}

    public static ErrorResponse of(ErrorCode code, List<ApiException.FieldError> fields, String requestId) {
        return new ErrorResponse(new Detail(
                code.name(),
                code.getMessage(),
                fields == null ? List.of() : fields,
                requestId,
                // 잠시 뒤 다시 하면 풀릴 수 있는 오류만 재시도 가능으로 알린다(명세 1절 오류 표)
                code == ErrorCode.INTERNAL_ERROR || code == ErrorCode.HOLIDAY_PROVIDER_UNAVAILABLE
        ));
    }
}