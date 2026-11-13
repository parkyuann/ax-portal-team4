package com.axportal.template;

import com.axportal.common.audit.AuditLog;
import com.axportal.common.audit.AuditLogRepository;
import com.axportal.common.dto.PageResponse;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.AdminGuard;
import com.axportal.lookup.AreaRepository;
import com.axportal.lookup.BusinessRepository;
import com.axportal.lookup.domain.Area;
import com.axportal.lookup.domain.Business;
import com.axportal.template.domain.TaskTemplate;
import com.axportal.template.dto.TaskTemplateResponse;
import com.axportal.template.dto.TemplatePatchRequest;
import com.axportal.template.dto.TemplateWriteRequest;
import java.util.List;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * TPL01~TPL04. 할 일 템플릿의 조회와 등록·수정. 전부 관리자 전용이다.
 *
 * 삭제 API는 없다. 분류와 같은 이유로 active=false로 내린다. 이미 만들어진
 * 할 일이 template_id로 이 행을 참조하고 있어 지우면 기록이 끊긴다.
 *
 * 템플릿을 고쳐도 기존 할 일은 바뀌지 않는다(명세 TPL04). 할 일이 생성 시점의
 * 값을 복사해 두기 때문이고, 여기서 따로 할 일을 건드리지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class TemplateAdminService {

    private final TaskTemplateRepository templateRepository;
    private final BusinessRepository businessRepository;
    private final AreaRepository areaRepository;
    private final AuditLogRepository auditLogRepository;
    private final AdminGuard adminGuard;

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_Q_LENGTH = 200;

    /** TPL01 목록. */
    @Transactional(readOnly = true)
    public PageResponse<TaskTemplateResponse> list(Long actorId, String businessId,
                                                   String q, Boolean active,
                                                   int page, int size) {
        adminGuard.require(actorId);
        // 쿼리 파라미터 문제는 명세 1.3에 따라 400 INVALID_QUERY다
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }

        Page<TaskTemplate> found = templateRepository.search(
                queryId(businessId), normalizeKeyword(q), active,
                PageRequest.of(page - 1, size));

        return PageResponse.of(found, found.getContent().stream()
                .map(this::toResponse)
                .toList());
    }

    /** TPL02 상세. 수정 폼 초기값으로 쓴다. */
    @Transactional(readOnly = true)
    public TaskTemplateResponse get(Long actorId, String templateId) {
        adminGuard.require(actorId);
        return toResponse(find(templateId));
    }

    /** TPL03 등록. */
    public TaskTemplateResponse create(Long actorId, TemplateWriteRequest request) {
        adminGuard.require(actorId);

        Long businessId = requireActiveBusiness(request.businessId());
        Long areaId = requireAreaOfBusiness(request.areaId(), businessId);

        TaskTemplate template = TaskTemplate.create(
                businessId,
                request.key().trim(),
                request.name().trim(),
                request.stage().trim(),
                areaId,
                request.tags() == null ? List.of() : request.tags(),
                request.base(),
                request.offset(),
                request.offsetLong(),
                request.offsetShort(),
                request.performer(),
                request.system(),
                bodyId(request.documentId()),
                request.needsReview() != null && request.needsReview(),
                request.active() == null || request.active());

        TaskTemplate saved = saveOrDuplicate(() -> templateRepository.saveAndFlush(template));
        audit("TEMPLATE_CREATE", saved.getId(), actorId);
        return toResponse(saved);
    }

    /** TPL04 수정. 보내지 않은 필드는 그대로 둔다. */
    public TaskTemplateResponse patch(Long actorId, String templateId,
                                      TemplatePatchRequest request) {
        adminGuard.require(actorId);

        TaskTemplate template = find(templateId);
        requireVersion(template.getVersion(), request.getVersion());

        if (request.getName() != null) {
            template.rename(request.getName().trim());
        }
        if (request.getStage() != null) {
            template.changeStage(request.getStage().trim());
        }
        if (request.getAreaId() != null) {
            template.changeArea(requireAreaOfBusiness(request.getAreaId(), template.getBusinessId()));
        }
        if (request.getTags() != null) {
            template.changeTags(request.getTags());
        }
        if (request.getBase() != null) {
            template.changeBase(request.getBase());
        }
        applyOffsets(template, request);
        if (request.isPerformerPresent()) {
            template.changePerformer(request.getPerformer());
        }
        if (request.isSystemPresent()) {
            template.changeSystemName(request.getSystem());
        }
        if (request.isDocumentIdPresent()) {
            template.changeDocument(bodyId(request.getDocumentId()));
        }
        if (request.getNeedsReview() != null) {
            template.changeNeedsReview(request.getNeedsReview());
        }
        if (request.getActive() != null) {
            template.changeActive(request.getActive());
        }

        try {
            templateRepository.saveAndFlush(template);
        } catch (DataIntegrityViolationException e) {
            // 없는 문서 id를 보낸 경우다
            throw new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                    new ApiException.FieldError("documentId", "NOT_FOUND",
                            "문서를 찾을 수 없습니다.")));
        }

        audit("TEMPLATE_UPDATE", template.getId(), actorId);
        return toResponse(template);
    }

    /**
     * 셋이 한 덩어리라 같이 적용한다.
     * offset은 NOT NULL이라 안 보내면 유지, offsetLong·offsetShort는 null을
     * 보내면 해제되어 기본 offset을 쓰게 된다.
     */
    private void applyOffsets(TaskTemplate template, TemplatePatchRequest request) {
        boolean touched = request.getOffset() != null
                || request.isOffsetLongPresent()
                || request.isOffsetShortPresent();
        if (!touched) {
            return;
        }
        template.changeOffsets(
                request.getOffset() == null ? template.getOffsetDays() : request.getOffset(),
                request.isOffsetLongPresent() ? request.getOffsetLong() : template.getOffsetDaysLong(),
                request.isOffsetShortPresent() ? request.getOffsetShort() : template.getOffsetDaysShort());
    }

    private TaskTemplate find(String templateId) {
        return templateRepository.findById(pathId(templateId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }

    /** 비활성 사업 아래에는 만들 수 없다. 분류 등록(LST05)과 같은 규칙이다. */
    private Long requireActiveBusiness(String businessId) {
        Long id = bodyId(businessId);
        businessRepository.findById(id)
                .filter(Business::isActive)
                .orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                        new ApiException.FieldError("businessId", "NOT_FOUND",
                                "사업을 찾을 수 없습니다."))));
        return id;
    }

    /**
     * 영역이 그 사업의 것인지 본다.
     * FK는 영역이 존재하는지만 보장한다. 남의 사업 영역을 붙이면 그 템플릿으로
     * 만든 할 일이 엉뚱한 사업의 담당자에게 간다.
     */
    private Long requireAreaOfBusiness(String areaId, Long businessId) {
        Long id = bodyId(areaId);
        Area area = areaRepository.findById(id)
                .orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                        new ApiException.FieldError("areaId", "NOT_FOUND",
                                "영역을 찾을 수 없습니다."))));
        if (!area.getBusinessId().equals(businessId)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                    new ApiException.FieldError("areaId", "BUSINESS_MISMATCH",
                            "이 사업의 영역이 아닙니다.")));
        }
        return id;
    }

    private void requireVersion(int current, int requested) {
        if (current != requested) {
            throw new ApiException(ErrorCode.VERSION_CONFLICT);
        }
    }

    /** (business_id, template_key) 유일 제약 위반을 422로 바꾼다. */
    private <T> T saveOrDuplicate(Supplier<T> save) {
        try {
            return save.get();
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                    new ApiException.FieldError("key", "DUPLICATE",
                            "이미 사용 중인 키입니다.")));
        }
    }

    private void audit(String action, Long targetId, Long actorId) {
        auditLogRepository.save(
                AuditLog.of(action, "TASK_TEMPLATE", String.valueOf(targetId), actorId));
    }

    private String normalizeKeyword(String q) {
        if (q == null) {
            return null;
        }
        String trimmed = q.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_Q_LENGTH) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        return trimmed;
    }

    /** 쿼리 파라미터와 경로 변수는 400, 요청 본문은 422다(명세 1.3). */
    private Long queryId(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }

    private Long pathId(String value) {
        return queryId(value);
    }

    private Long bodyId(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }
    }

    private TaskTemplateResponse toResponse(TaskTemplate t) {
        return new TaskTemplateResponse(
                String.valueOf(t.getId()),
                String.valueOf(t.getBusinessId()),
                t.getTemplateKey(),
                t.getName(),
                t.getStage(),
                String.valueOf(t.getAreaId()),
                t.getTags(),
                t.getBaseType(),
                t.getOffsetDays(),
                t.getOffsetDaysLong(),
                t.getOffsetDaysShort(),
                t.getPerformer(),
                t.getSystemName(),
                t.getDocumentId() == null ? null : String.valueOf(t.getDocumentId()),
                t.isNeedsReview(),
                t.isActive(),
                t.getVersion());
    }
}