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
    // 폐기한 서비스 토큰(명세 OPS08, 공통 테스트 P04). 토큰을 새로 발급받아야 한다
    TOKEN_REVOKED(HttpStatus.UNAUTHORIZED, "폐기된 서비스 토큰입니다."),
    // 연동 API에 사람 세션, 일반 API에 서비스 토큰을 쓴 경우(명세 1.2, 공통 테스트 P05)
    WRONG_AUTH_TYPE(HttpStatus.UNAUTHORIZED, "이 경로에서 쓸 수 없는 인증 방식입니다."),

    FORBIDDEN(HttpStatus.FORBIDDEN, "권한이 없습니다."),
    APPROVAL_REQUIRED(HttpStatus.FORBIDDEN, "승인 대기 중인 계정입니다."),
    USER_INACTIVE(HttpStatus.FORBIDDEN, "비활성 계정입니다."),
    READ_ONLY_ACCOUNT(HttpStatus.FORBIDDEN, "읽기 전용 계정은 변경할 수 없습니다."),
    CSRF_INVALID(HttpStatus.FORBIDDEN, "요청을 다시 시도해 주세요."),

    NOT_FOUND(HttpStatus.NOT_FOUND, "대상을 찾을 수 없습니다."),
    APPLICATION_NOT_FOUND(HttpStatus.NOT_FOUND, "가입 신청을 찾을 수 없습니다."),
    VERSION_CONFLICT(HttpStatus.CONFLICT, "다른 사용자가 먼저 변경했습니다. 최신 내용을 확인해 주세요."),
    // Idempotency-Key 규칙(명세 1절). 같은 키는 같은 본문으로만 다시 보낼 수 있다
    IDEMPOTENCY_KEY_REUSED(HttpStatus.CONFLICT, "같은 키로 다른 내용의 요청이 이미 있습니다. 새 키로 다시 시도해 주세요."),
    // 같은 키의 요청이 아직 처리 중이다. 끝난 뒤 다시 보내면 처음 응답을 받는다
    REQUEST_IN_PROGRESS(HttpStatus.CONFLICT, "같은 요청을 처리 중입니다. 잠시 후 다시 시도해 주세요."),
    ALREADY_APPROVED(HttpStatus.CONFLICT, "이미 승인된 사용자입니다."),
    INVALID_APPLICATION_STATE(HttpStatus.CONFLICT, "현재 신청 상태에서는 처리할 수 없습니다."),
    INVALID_USER_STATE(HttpStatus.CONFLICT, "현재 상태에서는 처리할 수 없습니다."),
    // 외부 키는 시스템 전체에서 하나뿐이다. 가져오기는 같은 사업의 이 키로 기존 과정을 찾아 고친다
    EXTERNAL_KEY_EXISTS(HttpStatus.CONFLICT, "이미 등록된 외부 키입니다."),
    // 가져오기 미리보기 뒤에 데이터나 설정이 바뀌어 그대로 적용할 수 없다. 미리보기를 다시 만든다
    PREVIEW_STALE(HttpStatus.CONFLICT, "미리보기 이후 데이터가 바뀌었습니다. 다시 검증해 주세요."),
    // 이미 적용·취소됐거나 만료된 가져오기 작업이다
    INVALID_IMPORT_STATE(HttpStatus.CONFLICT, "현재 상태에서는 처리할 수 없는 가져오기 작업입니다."),
    ALREADY_COMPLETED(HttpStatus.CONFLICT, "이미 완료된 할 일입니다."),
    ALREADY_REVIEWED(HttpStatus.CONFLICT, "이미 확인된 할 일입니다."),
    // 완료가 아닌 할 일을 취소하거나, 마감 없는 상시 업무를 완료하려는 경우다
    INVALID_TASK_STATE(HttpStatus.CONFLICT, "현재 상태에서는 처리할 수 없습니다."),
    // 파일 문서가 아닌데 파일을 요구한 경우다. LINK 문서에 DOC03·DOC06·DOC08을 부르면 여기다
    NOT_FILE_DOCUMENT(HttpStatus.CONFLICT, "파일 문서가 아닙니다."),
    // 템플릿·할 일·Q&A·의도가 참조 중인 문서는 지울 수 없다. 내리려면 active=false를 쓴다
    DOCUMENT_IN_USE(HttpStatus.CONFLICT, "사용 중인 문서라 삭제할 수 없습니다."),
    // 같은 사업 안에서 Q&A 키는 하나뿐이다. 가져오기는 이 키로 기존 Q&A를 찾아 고친다
    QA_KEY_EXISTS(HttpStatus.CONFLICT, "이미 등록된 Q&A 키입니다."),
    // 같은 사업 안에서 의도 키는 하나뿐이다. 가져오기는 이 키로 기존 의도를 찾아 고친다
    INTENT_KEY_EXISTS(HttpStatus.CONFLICT, "이미 등록된 의도 키입니다."),
    // 같은 의도 안에서 예시 문장은 하나뿐이다. 내려둔 예시와 같은 문장도 중복이다
    EXAMPLE_EXISTS(HttpStatus.CONFLICT, "이미 등록된 예시 질문입니다."),
    // 이미 후보를 고른 질문에 다른 후보를 고르거나 "답 없음"을 보내는 경우다. 명세 409 목록에 없어 추가가 필요하다
    ASK_ALREADY_HANDLED(HttpStatus.CONFLICT, "이미 처리된 질문입니다."),
    VALIDATION_ERROR(HttpStatus.UNPROCESSABLE_CONTENT, "입력값을 확인해 주세요."),
    // 질문에 개인정보 패턴이 있으면 저장하지 않고 거절한다(명세 ASK01)
    PERSONAL_DATA_DETECTED(HttpStatus.UNPROCESSABLE_CONTENT, "개인정보로 보이는 내용이 있어 질문할 수 없습니다."),
    FILE_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "파일이 너무 큽니다."),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "지원하지 않는 파일 형식입니다."),
    HOLIDAY_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 쉬는 날로 등록된 날짜입니다."),
    HOLIDAY_NOT_MANUAL(HttpStatus.CONFLICT, "공휴일은 자동으로 관리되어 삭제할 수 없습니다."),
    HOLIDAY_PROVIDER_UNAVAILABLE(HttpStatus.BAD_GATEWAY, "공휴일 정보를 가져오지 못했습니다. 잠시 후 다시 시도해 주세요."),
    // 다시 시도해도 풀리지 않는 설정 문제라 일시 장애(502)와 코드를 나눈다
    HOLIDAY_PROVIDER_NOT_CONFIGURED(HttpStatus.SERVICE_UNAVAILABLE, "공휴일 연동 설정이 필요합니다. 운영 담당자에게 문의해 주세요."),
    // 외부 연동에 일시적으로 닿지 못한 경우. 작업의 성공·실패를 알 수 없는 상태라
    // 호출한 쪽이 잠시 뒤 다시 물어봐야 한다
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "서비스에 연결하지 못했습니다. 잠시 후 다시 시도해 주세요."),
    // 지식 저장은 검색 색인까지 끝나야 성공이다. 색인에 닿지 못하면 저장을 되돌린다
    INDEX_UPDATE_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "검색 반영에 실패했습니다. 잠시 후 다시 시도해 주세요."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "요청을 처리하지 못했습니다.");

    private final HttpStatus status;
    private final String message;

    ErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }
}