package com.axportal.common.error;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.List;
import java.util.UUID;

/**
 * 모든 오류를 API 명세 형식으로 통일. 내부 예외와 스택은 노출하지 않음.
 *
 * 명세 1.3 기준으로 요청 본문 문제는 422 VALIDATION_ERROR, 쿼리 파라미터 문제는
 * 400 INVALID_QUERY 로 나눈다.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorResponse> handleApi(ApiException e, HttpServletRequest request) {
        return build(e.getErrorCode(), e.getFields(), request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException e,
                                                          HttpServletRequest request) {
        List<ApiException.FieldError> fields = e.getBindingResult().getFieldErrors().stream()
                .map(f -> new ApiException.FieldError(f.getField(), "INVALID", f.getDefaultMessage()))
                .toList();
        return build(ErrorCode.VALIDATION_ERROR, fields, request);
    }

    /**
     * 본문 JSON을 읽지 못할 때. 형식이 깨졌거나, 타입이 맞지 않거나,
     * 정의되지 않은 필드가 들어온 경우다(명세 1.1).
     * 파싱 메시지에 본문 일부가 들어 있을 수 있어 그대로 내보내지 않는다.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadableBody(HttpServletRequest request) {
        return build(ErrorCode.VALIDATION_ERROR, List.of(), request);
    }

    /**
     * 두 사람이 같은 대상을 동시에 바꾸면 커밋 시점에 터진다.
     * version 을 미리 비교해도 커밋 직전에 끼어든 요청까지는 막지 못한다.
     */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ErrorResponse> handleOptimisticLock(HttpServletRequest request) {
        return build(ErrorCode.VERSION_CONFLICT, List.of(), request);
    }

    /**
     * 필수 쿼리 파라미터가 빠진 경우.
     * 기본 처리로 두면 마지막 Exception 핸들러가 잡아 500이 나가므로
     * 명세의 400 INVALID_QUERY 로 돌린다.
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParam(MissingServletRequestParameterException e,
                                                            HttpServletRequest request) {
        List<ApiException.FieldError> fields =
                List.of(new ApiException.FieldError(e.getParameterName(), "REQUIRED", "필수 값입니다."));
        return build(ErrorCode.INVALID_QUERY, fields, request);
    }

    /** 쿼리 파라미터 타입이 맞지 않는 경우(예: active=abc, status=FOO, page=abc). */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException e,
                                                            HttpServletRequest request) {
        List<ApiException.FieldError> fields =
                List.of(new ApiException.FieldError(e.getName(), "INVALID", "형식을 확인해 주세요."));
        return build(ErrorCode.INVALID_QUERY, fields, request);
    }

    /**
     * 올린 파일이 멀티파트 제한을 넘은 경우.
     *
     * 톰캣이 본문을 다 읽기 전에 끊어 컨트롤러까지 오지 않는다. 기본 처리로 두면
     * 마지막 Exception 핸들러가 잡아 500이 나가는데, 파일이 크다는 사실은 사용자가
     * 고칠 수 있는 문제라 명세의 413 FILE_TOO_LARGE로 돌린다. 애플리케이션이 재는
     * 20MB와 톰캣의 25MB 사이도 같은 코드로 나가, 화면은 한 가지만 다루면 된다.
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleTooLarge(HttpServletRequest request) {
        return build(ErrorCode.FILE_TOO_LARGE, List.of(), request);
    }

    /**
     * 매핑 없는 경로(#119). Spring 6.1부터 예외로 던져지므로 아래 catch-all보다 먼저 잡아야
     * 500·error 로그가 아닌 404가 된다. 화면이 아직 없는 API를 먼저 부르는 경우가 여기다.
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResource(HttpServletRequest request) {
        return build(ErrorCode.NOT_FOUND, List.of(), request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception e, HttpServletRequest request) {
        String requestId = requestId(request);
        log.error("처리하지 못한 예외 requestId={}", requestId, e);
        return ResponseEntity.status(ErrorCode.INTERNAL_ERROR.getStatus())
                .body(ErrorResponse.of(ErrorCode.INTERNAL_ERROR, List.of(), requestId));
    }

    private ResponseEntity<ErrorResponse> build(ErrorCode code,
                                                List<ApiException.FieldError> fields,
                                                HttpServletRequest request) {
        return ResponseEntity.status(code.getStatus())
                .body(ErrorResponse.of(code, fields, requestId(request)));
    }

    private String requestId(HttpServletRequest request) {
        String id = request.getHeader("X-Request-Id");
        return id != null ? id : UUID.randomUUID().toString();
    }
}