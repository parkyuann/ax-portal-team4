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
import com.axportal.task.TemplateTaskSync;
import com.axportal.template.domain.TaskTemplate;
import com.axportal.template.dto.TaskTemplateResponse;
import com.axportal.template.dto.TemplatePatchRequest;
import com.axportal.template.dto.TemplateWriteRequest;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
 * 템플릿을 고치면 그 템플릿으로 만든 미완료 할 일에도 반영한다(운영 Q&A 23).
 * 완료된 할 일은 그대로 두고 건수만 감사 기록에 남긴다. 명세 TPL04는 "이후 등록하는
 * 과정부터 반영"이라 적었으나 운영 Q&A가 우선이다. 반영은 TemplateTaskSync가 맡는다.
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
    private final TemplateTaskSync taskSync;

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
                queryId(businessId), keywordPattern(q), active,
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
        String key = normalizeKey(request.key());
        requireUniqueKey(businessId, key);

        TaskTemplate template = TaskTemplate.create(
                businessId,
                key,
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

        try {
            templateRepository.saveAndFlush(template);
        } catch (DataIntegrityViolationException e) {
            // 키는 위에서 봤고 사업·영역도 먼저 봤다. 남는 제약은 문서 FK뿐이다
            throw documentNotFound();
        }

        audit("TEMPLATE_CREATE", template.getBusinessId(), template.getId(), actorId);
        return toResponse(template);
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
            // 같은 영역을 다시 보내면 검사하지 않는다. 영역을 내린 뒤 그 아래 템플릿을
            // 정리하려는데 수정 폼이 기존 areaId를 함께 보내면, 이름 수정이나 템플릿을
            // 내리는 것까지 비활성 영역이라는 이유로 막힌다
            Long areaId = bodyId(request.getAreaId());
            if (!areaId.equals(template.getAreaId())) {
                template.changeArea(
                        requireAreaOfBusiness(request.getAreaId(), template.getBusinessId()));
            }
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
            // 수정은 키를 건드리지 않아 문서 FK만 남는다
            throw documentNotFound();
        }

        TemplateTaskSync.Result synced = taskSync.apply(template);
        auditLogRepository.save(AuditLog.of(template.getBusinessId(), "TEMPLATE_UPDATE",
                "TASK_TEMPLATE", String.valueOf(template.getId()), actorId, Map.of(
                        "updatedTasks", String.valueOf(synced.updated()),
                        "mismatchedDone", String.valueOf(synced.mismatchedDone()),
                        "skippedBaseTypeChange", String.valueOf(synced.skippedBaseTypeChange()))));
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
     * 영역이 그 사업의 것이고 쓸 수 있는 상태인지 본다.
     * FK는 영역이 존재하는지만 보장한다. 남의 사업 영역을 붙이면 그 템플릿으로
     * 만든 할 일이 엉뚱한 사업의 담당자에게 간다.
     * 내려둔 영역에 새로 다는 것도 막는다. 사업 검사와 같은 규칙이다.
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
        // 남의 것이면 활성 여부를 알려 주지 않는다. 소속 검사가 먼저다
        if (!area.isActive()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                    new ApiException.FieldError("areaId", "INACTIVE",
                            "사용하지 않는 영역입니다.")));
        }
        return id;
    }

    private void requireVersion(int current, int requested) {
        if (current != requested) {
            throw new ApiException(ErrorCode.VERSION_CONFLICT);
        }
    }

    /**
     * 키를 대문자로 맞춘다.
     *
     * 유일 제약이 대소문자를 구분해서, 그대로 두면 한 사업에 TPL-A와 tpl-a가
     * 둘 다 들어간다. 가져오기가 이 값으로 기존 행을 찾으므로 같은 템플릿이
     * 두 줄이 되고, 그 과정에 할 일도 두 번 생긴다.
     *
     * 명세에 키 형식 규정이 없어 여기서 정한 값이다.
     * 터키어 로캘에서 i가 İ로 올라가는 것을 피하려고 Locale.ROOT를 쓴다.
     */
    private String normalizeKey(String key) {
        return key.trim().toUpperCase(Locale.ROOT);
    }

    /**
     * 키 중복을 저장 전에 본다.
     *
     * DB가 잡게 두면 문서 FK 위반과 구분할 수 없다. 둘 다 같은 예외로 올라와서,
     * 없는 문서를 붙인 사람이 "이미 사용 중인 키입니다"를 받게 된다.
     * 먼저 걸러 두면 저장에서 남는 무결성 위반은 문서 FK 하나뿐이다.
     *
     * 관리자 둘이 같은 키를 같은 순간에 등록하면 늦은 쪽이 유일 제약에 걸려
     * 문서 오류 메시지를 받는다. 저장 자체는 막히고 드문 경우라 이대로 둔다.
     */
    private void requireUniqueKey(Long businessId, String key) {
        if (templateRepository.existsByBusinessIdAndTemplateKey(businessId, key)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                    new ApiException.FieldError("key", "DUPLICATE",
                            "이미 사용 중인 키입니다.")));
        }
    }

    /**
     * documents에 엔티티가 아직 없어 문서 존재 확인을 FK에 맡긴다.
     * 문서 기능이 붙으면 다른 값들처럼 저장 전에 검사하도록 바꾼다.
     */
    private ApiException documentNotFound() {
        return new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                new ApiException.FieldError("documentId", "NOT_FOUND",
                        "문서를 찾을 수 없습니다.")));
    }

    private void audit(String action, Long businessId, Long targetId, Long actorId) {
        auditLogRepository.save(
                AuditLog.of(businessId, action, "TASK_TEMPLATE", String.valueOf(targetId), actorId));
    }

    /**
     * 찾을 말을 소문자 LIKE 패턴으로 바꾼다.
     *
     * 쿼리에서 concat으로 붙이지 않는 이유는 값이 null일 때 그 파라미터의 타입이
     * 정해지지 않아서다. Postgres가 bytea로 읽고 lower()에 넣을 수 없다고 거부해
     * q 없이 목록을 부르면 500이 난다. 여기서 패턴을 만들어 넘기면 쿼리의 lower()가
     * 컬럼에만 걸려 그 문제가 사라진다. 과정·문서 목록도 같은 모양이다.
     */
    private String keywordPattern(String q) {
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
        return "%" + trimmed.toLowerCase(Locale.ROOT) + "%";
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