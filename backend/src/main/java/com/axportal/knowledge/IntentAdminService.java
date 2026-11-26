package com.axportal.knowledge;

import com.axportal.common.audit.AuditLog;
import com.axportal.common.audit.AuditLogRepository;
import com.axportal.common.dto.PageResponse;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.AdminGuard;
import com.axportal.common.security.BusinessAccessGuard;
import com.axportal.document.DocumentRepository;
import com.axportal.document.domain.Document;
import com.axportal.knowledge.NlpKnowledgeClient.IntentIndexEntry;
import com.axportal.knowledge.NlpKnowledgeClient.NlpKnowledgeException;
import com.axportal.knowledge.domain.Intent;
import com.axportal.knowledge.domain.IntentTargetType;
import com.axportal.knowledge.domain.QaItem;
import com.axportal.knowledge.dto.IntentPatchRequest;
import com.axportal.knowledge.dto.IntentResponse;
import com.axportal.knowledge.dto.IntentWriteRequest;
import com.axportal.lookup.BusinessRepository;
import com.axportal.lookup.domain.Business;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * NLP01~NLP03. 의도의 조회와 등록·수정. 전부 관리자 전용이다.
 *
 * 삭제 API는 없다. 예시 질문이 이 행을 참조하고 있어 active=false로 내린다.
 *
 * 대상(targetKey)은 targetType에 따라 다르게 해석한다. 저장된 값에서 거꾸로 읽을 때도
 * 같은 규칙이다. 대상이 되는 Q&A나 문서를 나중에 내려도 의도는 그대로 두고, 질문을 받을
 * 때 현재 상태를 다시 확인한다. 의도를 저장하는 시점에 비활성 대상인 것만 막는다.
 *
 * 색인은 등록(NLP02)과 수정(NLP03)에서 같은 트랜잭션으로 맞춘다. 색인이 upsert라
 * 같은 요청을 다시 보내면 맞춰진다. 실패하면 저장을 되돌리고 503으로 알린다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class IntentAdminService {

    private final IntentRepository intentRepository;
    private final QaItemRepository qaRepository;
    private final DocumentRepository documentRepository;
    private final BusinessRepository businessRepository;
    private final AuditLogRepository auditLogRepository;
    private final NlpKnowledgeClient nlpKnowledgeClient;
    private final ExampleIndexPreparer examplePreparer;
    private final AdminGuard adminGuard;
    private final BusinessAccessGuard businessAccessGuard;

    /**
     * 화면 대상으로 허용할 경로. 쉼표로 구분한다.
     * 비어 있으면 형식만 검사한다. 사용자용 화면 경로가 정해지면 채운다(명세 17절).
     */
    @Value("${app.knowledge.screen-paths:}")
    private String screenPathsConfig;

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_Q_LENGTH = 200;
    private static final int MAX_SCREEN_PATH_LENGTH = 500;

    /** 슬래시로 시작하는 경로 문자만 허용한다. 스킴·호스트·쿼리·공백이 들어올 틈이 없다. */
    private static final Pattern SCREEN_PATH = Pattern.compile("^/[A-Za-z0-9\\-._~/]*$");

    /** 해석이 끝난 대상. 종류에 맞는 하나만 값이 있다. */
    private record Target(Long qaId, Long documentId, String screenPath) {
    }

    /** NLP01 목록. */
    @Transactional(readOnly = true)
    public PageResponse<IntentResponse> list(Long actorId, String businessId, String q,
                                             int page, int size) {
        adminGuard.require(actorId);
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        Long id = queryId(businessId);
        businessAccessGuard.require(actorId, id);

        Page<Intent> found = intentRepository.search(id, keywordPattern(q),
                PageRequest.of(page - 1, size));

        // Q&A 키를 한 번에 가져온다. 의도마다 따로 조회하면 목록 크기만큼 쿼리가 나간다
        Set<Long> qaIds = found.getContent().stream()
                .map(Intent::getTargetQaId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, String> qaKeys = qaRepository.findAllById(qaIds).stream()
                .collect(Collectors.toMap(QaItem::getId, QaItem::getQaKey));

        return PageResponse.of(found, found.getContent().stream()
                .map(i -> toResponse(i, targetKeyOf(i, qaKeys)))
                .toList());
    }

    /** NLP02 등록. */
    public IntentResponse create(Long actorId, IntentWriteRequest request) {
        adminGuard.require(actorId);

        Long businessId = requireActiveBusiness(request.businessId());
        String key = request.key().trim().toUpperCase(Locale.ROOT);
        if (intentRepository.existsByBusinessIdAndIntentKey(businessId, key)) {
            throw new ApiException(ErrorCode.INTENT_KEY_EXISTS);
        }

        Target target = resolveTarget(businessId, request.targetType(),
                normalizeTargetKey(request.targetType(), request.targetKey()));

        Intent intent = Intent.create(
                businessId,
                key,
                request.name().trim(),
                request.targetType(),
                target.qaId(),
                target.documentId(),
                target.screenPath(),
                request.active() == null || request.active());

        try {
            intentRepository.saveAndFlush(intent);
        } catch (DataIntegrityViolationException e) {
            // 키와 대상은 위에서 봤다. 남는 것은 같은 키를 동시에 넣은 경우뿐이다
            throw new ApiException(ErrorCode.INTENT_KEY_EXISTS);
        }

        String targetKey = targetKeyOf(intent);
        syncIndex(intent, targetKey);
        auditLogRepository.save(AuditLog.of(intent.getBusinessId(), "INTENT_CREATE", "INTENT",
                String.valueOf(intent.getId()), actorId));
        return toResponse(intent, targetKey);
    }

    /** NLP03 수정. 보내지 않은 필드는 그대로 둔다. */
    public IntentResponse update(Long actorId, String intentId, IntentPatchRequest request) {
        adminGuard.require(actorId);

        Intent intent = intentRepository.findById(queryId(intentId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        if (intent.getVersion() != request.version()) {
            throw new ApiException(ErrorCode.VERSION_CONFLICT);
        }

        // 감사 기록에는 어느 필드를 건드렸는지만 남긴다
        List<String> changed = new ArrayList<>();

        if (request.name() != null && !request.name().trim().equals(intent.getName())) {
            intent.rename(request.name().trim());
            changed.add("name");
        }
        applyTarget(intent, request, changed);
        if (request.active() != null && request.active() != intent.isActive()) {
            intent.changeActive(request.active());
            changed.add("active");
        }

        // 바뀐 것이 없으면 저장도 색인도 감사 기록도 하지 않는다
        if (changed.isEmpty()) {
            return toResponse(intent, targetKeyOf(intent));
        }

        try {
            intentRepository.saveAndFlush(intent);
        } catch (DataIntegrityViolationException e) {
            // 대상은 위에서 봤다. 검사 뒤에 대상 행이 사라진 경우뿐이다
            throw fieldError("targetKey", "NOT_FOUND", "대상을 찾을 수 없습니다.");
        }

        String targetKey = targetKeyOf(intent);
        syncIndex(intent, targetKey);
        // 의도를 켜고 끄면 검색에 쓰이는 활성 예시 목록이 달라진다
        if (changed.contains("active")) {
            examplePreparer.prepare(intent.getBusinessId());
        }
        auditLogRepository.save(AuditLog.of(intent.getBusinessId(), "INTENT_UPDATE", "INTENT",
                String.valueOf(intent.getId()), actorId,
                Map.of("fields", String.join(",", changed))));
        return toResponse(intent, targetKey);
    }

    /**
     * 대상을 바꾼다.
     *
     * 종류를 바꾸려면 targetKey도 함께 와야 한다. targetKey만 오면 지금 종류로 해석한다.
     * 같은 종류에 같은 값을 다시 보내면 검사하지 않는다. 대상을 내린 뒤 이름만 고치려는데
     * 수정 폼이 기존 targetKey를 함께 보내면, 그 수정까지 비활성 대상이라는 이유로
     * 막힌다.
     */
    private void applyTarget(Intent intent, IntentPatchRequest request, List<String> changed) {
        IntentTargetType type = request.targetType() != null
                ? request.targetType() : intent.getTargetType();
        boolean typeChanged = type != intent.getTargetType();

        if (typeChanged && request.targetKey() == null) {
            throw fieldError("targetKey", "REQUIRED",
                    "대상 종류를 바꾸려면 targetKey도 함께 보내야 합니다.");
        }
        if (request.targetKey() == null) {
            return;
        }

        String key = normalizeTargetKey(type, request.targetKey());
        if (!typeChanged && key.equals(targetKeyOf(intent))) {
            return;
        }

        Target target = resolveTarget(intent.getBusinessId(), type, key);
        intent.changeTarget(type, target.qaId(), target.documentId(), target.screenPath());
        if (typeChanged) {
            changed.add("targetType");
        }
        changed.add("targetKey");
    }

    /**
     * targetKey를 종류에 맞는 대상으로 바꾼다. 못 찾거나 쓸 수 없으면 422다(명세 12절).
     * 남의 사업 대상과 없는 대상은 같은 오류로 돌려 존재 여부를 알려 주지 않는다.
     */
    private Target resolveTarget(Long businessId, IntentTargetType type, String targetKey) {
        return switch (type) {
            case QA -> {
                QaItem qa = qaRepository.findByBusinessIdAndQaKey(businessId, targetKey)
                        .orElseThrow(this::targetNotFound);
                if (!qa.isActive()) {
                    throw targetInactive();
                }
                yield new Target(qa.getId(), null, null);
            }
            case DOC -> {
                Long documentId = parseDocumentId(targetKey);
                Document document = documentRepository.findById(documentId)
                        .filter(d -> d.getBusinessId().equals(businessId))
                        .orElseThrow(this::targetNotFound);
                if (!document.isActive()) {
                    throw targetInactive();
                }
                yield new Target(null, document.getId(), null);
            }
            case SCREEN -> {
                requireScreenPath(targetKey);
                yield new Target(null, null, targetKey);
            }
        };
    }

    /**
     * 화면 경로를 검사한다. 형식을 먼저 보고, 허용 목록이 설정돼 있으면 정확히 일치해야 한다.
     * ".."와 "//"는 문자 집합만으로는 걸러지지 않아 따로 막는다.
     */
    private void requireScreenPath(String path) {
        if (path.length() > MAX_SCREEN_PATH_LENGTH
                || !SCREEN_PATH.matcher(path).matches()
                || path.contains("..")
                || path.contains("//")) {
            throw fieldError("targetKey", "INVALID_PATH", "내부 화면 경로 형식이 아닙니다.");
        }
        Set<String> allowed = allowedScreenPaths();
        if (!allowed.isEmpty() && !allowed.contains(path)) {
            throw fieldError("targetKey", "NOT_ALLOWED", "허용되지 않은 화면 경로입니다.");
        }
    }

    /** 설정 가져오기(IMP06) 미리보기가 같은 규칙으로 화면 경로를 검사한다. */
    public void checkScreenPath(String path) {
        requireScreenPath(path);
    }

    private Set<String> allowedScreenPaths() {
        if (screenPathsConfig == null || screenPathsConfig.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(screenPathsConfig.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toCollection(HashSet::new));
    }

    private Long parseDocumentId(String targetKey) {
        try {
            return Long.parseLong(targetKey);
        } catch (NumberFormatException e) {
            throw fieldError("targetKey", "INVALID", "문서 id 형식이 아닙니다.");
        }
    }

    /** QA 키는 저장할 때 대문자로 맞춘 값이라 찾을 때도 같은 모양으로 맞춘다. */
    private String normalizeTargetKey(IntentTargetType type, String targetKey) {
        String trimmed = targetKey.trim();
        return type == IntentTargetType.QA ? trimmed.toUpperCase(Locale.ROOT) : trimmed;
    }

    /** 저장된 대상 컬럼에서 targetKey를 거꾸로 만든다. */
    private String targetKeyOf(Intent intent) {
        Map<Long, String> qaKeys = Map.of();
        if (intent.getTargetQaId() != null) {
            qaKeys = qaRepository.findById(intent.getTargetQaId())
                    .map(q -> Map.of(q.getId(), q.getQaKey()))
                    .orElse(Map.of());
        }
        return targetKeyOf(intent, qaKeys);
    }

    private String targetKeyOf(Intent intent, Map<Long, String> qaKeys) {
        return switch (intent.getTargetType()) {
            case QA -> qaKeys.get(intent.getTargetQaId());
            case DOC -> String.valueOf(intent.getTargetDocumentId());
            case SCREEN -> intent.getTargetScreenPath();
        };
    }

    /** 검색 색인에 맞춘다. 실패하면 503으로 올려 저장을 되돌린다. */
    private void syncIndex(Intent intent, String targetKey) {
        try {
            nlpKnowledgeClient.syncIntent(new IntentIndexEntry(
                    intent.getId(), intent.getBusinessId(), intent.getIntentKey(),
                    intent.getName(), intent.getTargetType().name(), targetKey,
                    intent.isActive()));
        } catch (NlpKnowledgeException e) {
            log.warn("의도 색인에 실패했습니다. id={}", intent.getId(), e);
            throw new ApiException(ErrorCode.INDEX_UPDATE_FAILED);
        }
    }

    /** 비활성 사업 아래에는 만들 수 없다. Q&A 등록과 같은 규칙이다. */
    private Long requireActiveBusiness(String businessId) {
        Long id = bodyId(businessId);
        businessRepository.findById(id)
                .filter(Business::isActive)
                .orElseThrow(() -> fieldError("businessId", "NOT_FOUND", "사업을 찾을 수 없습니다."));
        return id;
    }

    private ApiException targetNotFound() {
        return fieldError("targetKey", "NOT_FOUND", "대상을 찾을 수 없습니다.");
    }

    private ApiException targetInactive() {
        return fieldError("targetKey", "INACTIVE", "사용하지 않는 대상입니다.");
    }

    private ApiException fieldError(String field, String code, String message) {
        return new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                new ApiException.FieldError(field, code, message)));
    }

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

    private Long bodyId(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }
    }

    private IntentResponse toResponse(Intent i, String targetKey) {
        return new IntentResponse(
                String.valueOf(i.getId()),
                String.valueOf(i.getBusinessId()),
                i.getIntentKey(),
                i.getName(),
                i.getTargetType(),
                targetKey,
                i.isActive(),
                i.getVersion());
    }
}