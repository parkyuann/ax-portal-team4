package com.axportal.common.security;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import java.util.Set;

/**
 * 서비스 토큰으로 들어온 연동 API 요청의 주체(명세 F25). 사람(UserPrincipal)과 섞이지 않는다.
 *
 * ServiceTokenFilter가 요청마다 DB에서 다시 읽어 만든다. 세션에 저장하지 않으므로
 * 관리자가 폐기하거나 허용 사업을 바꾸면 다음 요청부터 바로 반영된다.
 *
 * @param clientId    api_clients.id
 * @param businessIds 이 토큰으로 읽을 수 있는 사업
 */
public record ServicePrincipal(Long clientId, Set<Long> businessIds) {

    /** 토큰에 허용되지 않은 사업이면 403이다(명세 INT01·INT02 "토큰 허용 사업 확인"). */
    public void requireBusiness(Long businessId) {
        if (!businessIds.contains(businessId)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
    }
}
