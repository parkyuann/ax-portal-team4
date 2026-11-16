package com.axportal.common.security;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.lookup.BusinessRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 그 사람이 그 사업에 닿을 수 있는지 본다.
 *
 * businessId는 필터이지 권한이 아니다(명세 1.1). 클라이언트가 값을 바꿔 남의 사업
 * 데이터를 보는 것을 서버가 매번 막아야 한다. 분류 목록(LST02)과 문서(DOC01·DOC02)가
 * 같은 판정을 쓰므로 한 곳에 둔다. 복사해 두면 한쪽만 고쳤을 때 조용히 어긋난다.
 *
 * 관리자는 비활성 사업도 조회할 수 있다. findAccessibleByUserId는 active=true만
 * 돌려주므로 그대로 쓰면 관리자도 403이 되고, 사업을 되살리기 전에 안을 확인할 수 없다.
 * 존재하지 않는 사업도 403으로 두어 존재 여부를 흘리지 않는다.
 */
@Component
@RequiredArgsConstructor
public class BusinessAccessGuard {

    private final BusinessRepository businessRepository;
    private final AdminGuard adminGuard;

    public void require(Long userId, Long businessId) {
        if (adminGuard.isGlobalAdmin(userId)) {
            if (!businessRepository.existsById(businessId)) {
                throw new ApiException(ErrorCode.FORBIDDEN);
            }
            return;
        }

        boolean allowed = businessRepository.findAccessibleByUserId(userId).stream()
                .anyMatch(b -> b.getId().equals(businessId));
        if (!allowed) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
    }
}