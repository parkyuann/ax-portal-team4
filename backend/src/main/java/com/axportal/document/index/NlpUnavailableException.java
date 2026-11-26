package com.axportal.document.index;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;

/**
 * NLP 호출 실패. 지금은 색인 스케줄러(DocumentIndexService)가 잡아 다음 회차에 다시
 * 보내므로 HTTP 응답으로 나가지 않는다. 응답까지 올라오면 503 SERVICE_UNAVAILABLE이다.
 *
 * ApiException을 상속해 GlobalExceptionHandler의 handleApi가 그대로 받는다.
 * 전용 핸들러를 두면 common.error가 이 패키지를 알아야 해서 방향이 뒤집힌다.
 *
 * 재시도 판단은 호출한 쪽에서 한다.
 * 클라이언트가 자체 재시도하면 포털의 재시도 정책과 겹친다.
 */
public class NlpUnavailableException extends ApiException {

    public NlpUnavailableException(Throwable cause) {
        super(ErrorCode.SERVICE_UNAVAILABLE);
        // ApiException에 cause를 받는 생성자가 없어 여기서 붙인다.
        // 위 생성자가 cause를 설정하지 않으므로 initCause를 쓸 수 있다
        initCause(cause);
    }
}