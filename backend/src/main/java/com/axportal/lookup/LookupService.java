package com.axportal.lookup;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.AdminGuard;
import com.axportal.lookup.domain.Business;
import com.axportal.lookup.dto.BusinessItemsResponse;
import com.axportal.lookup.dto.BusinessResponse;
import com.axportal.lookup.dto.LookupItemsResponse;
import com.axportal.lookup.dto.LookupResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** LST01·LST02. 사업과 분류 목록. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LookupService {

    private final BusinessRepository businessRepository;
    private final OrgUnitRepository orgUnitRepository;
    private final AreaRepository areaRepository;
    private final DocumentTypeRepository documentTypeRepository;
    private final AdminGuard adminGuard;

    /** LST01. 역할이 없으면 빈 목록이다. 승인은 됐지만 역할 배정을 기다리는 상태다. */
    public BusinessItemsResponse listBusinesses(Long userId) {
        List<BusinessResponse> items = businessRepository.findAccessibleByUserId(userId).stream()
                .map(this::toBusinessResponse)
                .toList();
        return new BusinessItemsResponse(items);
    }

    /** LST02. active를 생략하면 비활성까지 전부 반환한다. */
    public LookupItemsResponse listLookups(Long userId, String kind, String businessId, Boolean active) {
        Long bizId = parseId(businessId);
        requireBusinessAccess(userId, bizId);

        List<LookupResponse> items = switch (kind) {
            case "org-units" -> (active == null
                    ? orgUnitRepository.findByBusinessIdOrderByDisplayOrderAscIdAsc(bizId)
                    : orgUnitRepository.findByBusinessIdAndActiveOrderByDisplayOrderAscIdAsc(bizId, active))
                    .stream()
                    .map(o -> new LookupResponse(
                            String.valueOf(o.getId()), String.valueOf(o.getBusinessId()),
                            o.getCode(), o.getName(), o.isActive(), o.getDisplayOrder(), o.getVersion(),
                            o.isPublic(), null))
                    .toList();

            case "areas" -> (active == null
                    ? areaRepository.findByBusinessIdOrderByDisplayOrderAscIdAsc(bizId)
                    : areaRepository.findByBusinessIdAndActiveOrderByDisplayOrderAscIdAsc(bizId, active))
                    .stream()
                    .map(a -> new LookupResponse(
                            String.valueOf(a.getId()), String.valueOf(a.getBusinessId()),
                            a.getCode(), a.getName(), a.isActive(), a.getDisplayOrder(), a.getVersion(),
                            null, a.isAllowCrossAreaRead()))
                    .toList();

            case "document-types" -> (active == null
                    ? documentTypeRepository.findByBusinessIdOrderByDisplayOrderAscIdAsc(bizId)
                    : documentTypeRepository.findByBusinessIdAndActiveOrderByDisplayOrderAscIdAsc(bizId, active))
                    .stream()
                    .map(d -> new LookupResponse(
                            String.valueOf(d.getId()), String.valueOf(d.getBusinessId()),
                            d.getCode(), d.getName(), d.isActive(), d.getDisplayOrder(), d.getVersion(),
                            null, null))
                    .toList();

            default -> throw new ApiException(ErrorCode.INVALID_QUERY);
        };

        return new LookupItemsResponse(items);
    }

    /**
     * businessId는 필터이지 권한이 아니다(명세 1.1).
     * 값을 바꿔 남의 사업 조직 구조를 보는 것을 여기서 막는다.
     *
     * 관리자는 비활성 사업도 조회할 수 있다. findAccessibleByUserId는
     * active=true만 돌려주므로 그대로 쓰면 관리자도 403이 되고,
     * 사업을 되살리기 전에 안의 조직·영역을 확인할 수 없다.
     * 존재하지 않는 사업도 403으로 두어 존재 여부를 흘리지 않는다.
     */
    private void requireBusinessAccess(Long userId, Long businessId) {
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

    private BusinessResponse toBusinessResponse(Business b) {
        return new BusinessResponse(
                String.valueOf(b.getId()), b.getCode(), b.getName(),
                b.isActive(), b.getDisplayOrder(), b.getVersion());
    }

    private Long parseId(String id) {
        try {
            return Long.parseLong(id);
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }
}
