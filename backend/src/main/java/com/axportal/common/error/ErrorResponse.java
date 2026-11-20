package com.axportal.common.error;

import java.util.List;
import java.util.Set;

/** API 명세 1.3의 오류 응답 형식.
 * 성공 응답은 DTO 그대로 내보내기, 오류만 error로 감싸서 내보내기
 */
public record ErrorResponse(Detail error) {

    /**
     * 잠시 뒤 다시 하면 풀릴 수 있는 오류(명세 1절 오류 표).
     *
     * 상태 코드로 정하지 않는다. HOLIDAY_PROVIDER_NOT_CONFIGURED도 503이지만
     * 설정을 고치기 전에는 몇 번을 다시 해도 같은 결과라 여기 넣지 않는다.
     * REQUEST_IN_PROGRESS는 같은 키의 요청이 끝나면 풀리므로 넣는다.
     */
    private static final Set<ErrorCode> RETRYABLE = Set.of(
            ErrorCode.INTERNAL_ERROR,
            ErrorCode.HOLIDAY_PROVIDER_UNAVAILABLE,
            ErrorCode.SERVICE_UNAVAILABLE,
            ErrorCode.REQUEST_IN_PROGRESS);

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
                RETRYABLE.contains(code)));
    }
}