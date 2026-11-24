package com.axportal.lookup;

import com.axportal.common.audit.AuditLog;
import com.axportal.common.audit.AuditLogRepository;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.AdminGuard;
import com.axportal.lookup.domain.Area;
import com.axportal.lookup.domain.Business;
import com.axportal.lookup.domain.DocumentType;
import com.axportal.lookup.domain.OrgUnit;
import com.axportal.lookup.dto.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * LST03~LST06. 사업과 분류의 등록·수정. 관리자 전용이다.
 *
 * 삭제 API는 없다. 명세대로 active=false로 내린다.
 * 참조 중인 데이터가 끊기지 않게 하기 위해서다.
 *
 * 감사 로그를 남긴다. 명세 4절에는 요구가 없지만 isPublic과 active는
 * 누가 무엇을 볼 수 있는지를 바꾸는 값이라, 기록이 없으면 나중에
 * 권한 문제를 추적할 수 없다. changes(before/after)는 AuditLog 엔티티가
 * 아직 매핑하지 않아 기본 네 필드만 남긴다.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class LookupAdminService {

    private final BusinessRepository businessRepository;
    private final OrgUnitRepository orgUnitRepository;
    private final AreaRepository areaRepository;
    private final DocumentTypeRepository documentTypeRepository;
    private final AuditLogRepository auditLogRepository;
    private final AdminGuard adminGuard;

    private static final Set<String> KINDS = Set.of("org-units", "areas", "document-types");

    private void requireKind(String kind) {
        if (!KINDS.contains(kind)) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }

    /**
     * isPublic은 조직 단위, allowCrossAreaRead는 영역에만 있는 값이다.
     * 해당 없는 kind에 보내면 조용히 버리지 않고 거부한다.
     * 버리면 호출한 쪽은 설정된 줄 알고, 그 오해가 화면까지 그대로 올라간다.
     */
    private void requireApplicable(String kind, Boolean isPublic, Boolean allowCrossAreaRead) {
        List<ApiException.FieldError> errors = new ArrayList<>();
        if (isPublic != null && !"org-units".equals(kind)) {
            errors.add(new ApiException.FieldError(
                    "isPublic", "NOT_APPLICABLE", "조직 단위에만 쓰는 값입니다."));
        }
        if (allowCrossAreaRead != null && !"areas".equals(kind)) {
            errors.add(new ApiException.FieldError(
                    "allowCrossAreaRead", "NOT_APPLICABLE", "영역에만 쓰는 값입니다."));
        }
        if (!errors.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, errors);
        }
    }

    // ========== LST03 사업 등록 ==========

    public BusinessResponse createBusiness(Long actorId, BusinessWriteRequest request) {
        adminGuard.require(actorId);

        Business business = Business.create(
                request.code(), request.name(),
                request.active() == null || request.active(),
                request.order() == null ? 0 : request.order());

        Business saved = saveOrDuplicate(() -> businessRepository.saveAndFlush(business));
        audit("BUSINESS_CREATE", "BUSINESS", saved.getId(), saved.getId(), actorId);
        return toResponse(saved);
    }

    // ========== LST04 사업 수정 ==========

    public BusinessResponse patchBusiness(Long actorId, String businessId, BusinessPatchRequest request) {
        adminGuard.require(actorId);

        Business business = businessRepository.findById(parseId(businessId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        requireVersion(business.getVersion(), request.version());

        business.update(request.name(), request.active(), request.order());
        businessRepository.saveAndFlush(business);
        audit("BUSINESS_UPDATE", "BUSINESS", business.getId(), business.getId(), actorId);
        return toResponse(business);
    }

    // ========== LST05 분류 등록 ==========

    public LookupResponse createLookup(Long actorId, String kind, LookupWriteRequest request) {
        adminGuard.require(actorId);
        requireKind(kind);
        requireApplicable(kind, request.isPublic(), request.allowCrossAreaRead());

        Long businessId = parseId(request.businessId());
        businessRepository.findById(businessId)
                .filter(Business::isActive)
                .orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_ERROR,
                        List.of(new ApiException.FieldError(
                                "businessId", "NOT_FOUND", "사업을 찾을 수 없습니다."))));

        boolean active = request.active() == null || request.active();
        int order = request.order() == null ? 0 : request.order();

        return switch (kind) {
            case "org-units" -> {
                OrgUnit o = OrgUnit.create(businessId, request.code(), request.name(), active, order,
                        request.isPublic() != null && request.isPublic());
                OrgUnit saved = saveOrDuplicate(() -> orgUnitRepository.saveAndFlush(o));
                audit("LOOKUP_CREATE", "ORG_UNIT", saved.getBusinessId(), saved.getId(), actorId);
                yield toResponse(saved);
            }
            case "areas" -> {
                Area a = Area.create(businessId, request.code(), request.name(), active, order,
                        request.allowCrossAreaRead() != null && request.allowCrossAreaRead());
                Area saved = saveOrDuplicate(() -> areaRepository.saveAndFlush(a));
                audit("LOOKUP_CREATE", "AREA", saved.getBusinessId(), saved.getId(), actorId);
                yield toResponse(saved);
            }
            case "document-types" -> {
                DocumentType d = DocumentType.create(businessId, request.code(), request.name(), active, order);
                DocumentType saved = saveOrDuplicate(() -> documentTypeRepository.saveAndFlush(d));
                audit("LOOKUP_CREATE", "DOCUMENT_TYPE", saved.getBusinessId(), saved.getId(), actorId);
                yield toResponse(saved);
            }
            default -> throw new ApiException(ErrorCode.INVALID_QUERY);
        };
    }

    // ========== LST06 분류 수정 ==========

    public LookupResponse patchLookup(Long actorId, String kind, String id, LookupPatchRequest request) {
        adminGuard.require(actorId);
        requireKind(kind);
        requireApplicable(kind, request.isPublic(), request.allowCrossAreaRead());
        Long lookupId = parseId(id);

        return switch (kind) {
            case "org-units" -> {
                OrgUnit o = orgUnitRepository.findById(lookupId)
                        .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
                requireVersion(o.getVersion(), request.version());
                o.update(request.name(), request.active(), request.order(), request.isPublic());
                orgUnitRepository.saveAndFlush(o);
                audit("LOOKUP_UPDATE", "ORG_UNIT", o.getBusinessId(), o.getId(), actorId);
                yield toResponse(o);
            }
            case "areas" -> {
                Area a = areaRepository.findById(lookupId)
                        .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
                requireVersion(a.getVersion(), request.version());
                a.update(request.name(), request.active(), request.order(), request.allowCrossAreaRead());
                areaRepository.saveAndFlush(a);
                audit("LOOKUP_UPDATE", "AREA", a.getBusinessId(), a.getId(), actorId);
                yield toResponse(a);
            }
            case "document-types" -> {
                DocumentType d = documentTypeRepository.findById(lookupId)
                        .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
                requireVersion(d.getVersion(), request.version());
                d.update(request.name(), request.active(), request.order());
                documentTypeRepository.saveAndFlush(d);
                audit("LOOKUP_UPDATE", "DOCUMENT_TYPE", d.getBusinessId(), d.getId(), actorId);
                yield toResponse(d);
            }
            default -> throw new ApiException(ErrorCode.INVALID_QUERY);
        };
    }

    // ---------------------------------------------------------

    private void audit(String action, String targetType, Long businessId, Long targetId,
                       Long actorId) {
        auditLogRepository.save(AuditLog.of(businessId, action, targetType, String.valueOf(targetId), actorId));
    }

    private void requireVersion(int current, int requested) {
        if (current != requested) {
            throw new ApiException(ErrorCode.VERSION_CONFLICT);
        }
    }

    /**
     * code 유일성은 DB 제약이 지킨다. 위반을 422로 바꿔 어느 필드인지 알려준다.
     * 다른 무결성 위반도 같은 메시지가 되지만, businessId는 미리 검사하고
     * 길이는 @Size가 막으므로 실제로는 code 중복만 여기로 온다.
     */
    private <T> T saveOrDuplicate(java.util.function.Supplier<T> save) {
        try {
            return save.get();
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR,
                    List.of(new ApiException.FieldError("code", "DUPLICATE", "이미 사용 중인 코드입니다.")));
        }
    }

    private BusinessResponse toResponse(Business b) {
        return new BusinessResponse(String.valueOf(b.getId()), b.getCode(), b.getName(),
                b.isActive(), b.getDisplayOrder(), b.getVersion());
    }

    private LookupResponse toResponse(OrgUnit o) {
        return new LookupResponse(String.valueOf(o.getId()), String.valueOf(o.getBusinessId()),
                o.getCode(), o.getName(), o.isActive(), o.getDisplayOrder(), o.getVersion(),
                o.isPublic(), null);
    }

    private LookupResponse toResponse(Area a) {
        return new LookupResponse(String.valueOf(a.getId()), String.valueOf(a.getBusinessId()),
                a.getCode(), a.getName(), a.isActive(), a.getDisplayOrder(), a.getVersion(),
                null, a.isAllowCrossAreaRead());
    }

    private LookupResponse toResponse(DocumentType d) {
        return new LookupResponse(String.valueOf(d.getId()), String.valueOf(d.getBusinessId()),
                d.getCode(), d.getName(), d.isActive(), d.getDisplayOrder(), d.getVersion(),
                null, null);
    }

    private Long parseId(String id) {
        try {
            return Long.parseLong(id);
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }
}
