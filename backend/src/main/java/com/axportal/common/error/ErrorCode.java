package com.axportal.common.error;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/** API 명세 1.3의 오류 코드. */
@Getter
public enum ErrorCode {

    INVALID_QUERY(HttpStatus.BAD_REQUEST, "요청 조건을 확인해 주세요."),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
    SESSION_EXPIRED(HttpStatus.UNAUTHORIZED, "세션이 만료되었습니다. 다시 로그인해 주세요."),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "이메일 또는 이름을 확인해 주세요."),
    EMPLOYEE_NOT_FOUND(HttpStatus.UNAUTHORIZED, "등록된 직원 정보를 찾을 수 없습니다."),

    FORBIDDEN(HttpStatus.FORBIDDEN, "권한이 없습니다."),
    APPROVAL_REQUIRED(HttpStatus.FORBIDDEN, "승인 대기 중인 계정입니다."),
    USER_INACTIVE(HttpStatus.FORBIDDEN, "비활성 계정입니다."),
    CSRF_INVALID(HttpStatus.FORBIDDEN, "요청을 다시 시도해 주세요."),

    NOT_FOUND(HttpStatus.NOT_FOUND, "대상을 찾을 수 없습니다."),
    APPLICATION_NOT_FOUND(HttpStatus.NOT_FOUND, "가입 신청을 찾을 수 없습니다."),
    VERSION_CONFLICT(HttpStatus.CONFLICT, "다른 사용자가 먼저 변경했습니다. 최신 내용을 확인해 주세요."),
    ALREADY_APPROVED(HttpStatus.CONFLICT, "이미 승인된 사용자입니다."),
    INVALID_APPLICATION_STATE(HttpStatus.CONFLICT, "현재 신청 상태에서는 처리할 수 없습니다."),
    INVALID_USER_STATE(HttpStatus.CONFLICT, "현재 상태에서는 처리할 수 없습니다."),
    VALIDATION_ERROR(HttpStatus.UNPROCESSABLE_CONTENT, "입력값을 확인해 주세요."),
    HOLIDAY_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 쉬는 날로 등록된 날짜입니다."),
    HOLIDAY_NOT_MANUAL(HttpStatus.CONFLICT, "공휴일은 자동으로 관리되어 삭제할 수 없습니다."),
    HOLIDAY_PROVIDER_UNAVAILABLE(HttpStatus.BAD_GATEWAY, "공휴일 정보를 가져오지 못했습니다. 잠시 후 다시 시도해 주세요."),
    // 다시 시도해도 풀리지 않는 설정 문제라 일시 장애(502)와 코드를 나눈다
    HOLIDAY_PROVIDER_NOT_CONFIGURED(HttpStatus.SERVICE_UNAVAILABLE, "공휴일 연동 설정이 필요합니다. 운영 담당자에게 문의해 주세요."),
    // 외부 연동에 일시적으로 닿지 못한 경우. 작업의 성공·실패를 알 수 없는 상태라
    // 호출한 쪽이 잠시 뒤 다시 물어봐야 한다
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "서비스에 연결하지 못했습니다. 잠시 후 다시 시도해 주세요."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "요청을 처리하지 못했습니다.");

    private final HttpStatus status;
    private final String message;

    ErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }
}