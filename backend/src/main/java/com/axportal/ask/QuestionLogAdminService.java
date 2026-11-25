package com.axportal.ask;

import com.axportal.ask.domain.QuestionLog;
import com.axportal.ask.dto.QuestionLogPatchRequest;
import com.axportal.ask.dto.QuestionLogResponse;
import com.axportal.common.audit.AuditLog;
import com.axportal.common.audit.AuditLogRepository;
import com.axportal.common.dto.PageResponse;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.AdminGuard;
import com.axportal.common.security.BusinessAccessGuard;
import com.axportal.knowledge.IntentRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * NLP10, NLP11 질문 기록 관리. 전부 관리자 전용이다.
 *
 * 질문 기록을 보고 처리 상태를 남기는 일만 한다. 질문을 예시나 Q&A로 옮기는 것은
 * 관리자가 NLP05·NLP08 등 기존 API로 직접 하며, 여기서는 연결한 의도(linkedIntentId)만
 * 기록한다. 자동으로 학습 데이터에 넣지 않는다(명세 NLP11).
 *
 * 개인정보가 걸린 질문은 가려진 문장만 기록된다.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class QuestionLogAdminService {

    private static final int MAX_PAGE_SIZE = 100;

    private final QuestionLogRepository questionLogRepository;
    private final IntentRepository intentRepository;
    private final AuditLogRepository auditLogRepository;
    private final AdminGuard adminGuard;
    private final BusinessAccessGuard businessAccessGuard;

    /** NLP10 목록. 최신순이다. */
    @Transactional(readOnly = true)
    public PageResponse<QuestionLogResponse> list(Long actorId, String businessId,
                                                  String noAnswer, boolean unansweredOnly, String status,
                                                  int page, int size) {
        adminGuard.require(actorId);
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        Long id = queryId(businessId);
        businessAccessGuard.require(actorId, id);

        Page<QuestionLog> found = questionLogRepository.search(
                id, queryBoolean(noAnswer), unansweredOnly, AskResultType.NO_ANSWER.dbValue(),
                queryStatus(status),
                PageRequest.of(page - 1, size));

        return PageResponse.of(found, found.getContent().stream()
                .map(this::toResponse)
                .toList());
    }

    /**
     * NLP11 처리. 상태는 필수이고 resolution과 linkedIntentId는 보낸 것만 바꾼다.
     *
     * 사용자가 같은 질문에 후보를 고르거나 답 없음을 알리는 요청(ASK02·ASK03)과 같은 행을
     * 건드리므로 행 잠금을 걸어 줄 세운다.
     */
    public QuestionLogResponse update(Long actorId, String logId,
                                      QuestionLogPatchRequest request) {
        adminGuard.require(actorId);

        QuestionLog log = questionLogRepository.findByIdForUpdate(queryId(logId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        if (log.getVersion() != request.getVersion()) {
            throw new ApiException(ErrorCode.VERSION_CONFLICT);
        }

        // 값을 바꾸기 전에 검증을 모두 끝낸다. 중간에 거절하면 앞서 바꾼 값이 남지 않게 한다
        Long linked = null;
        boolean linkChanged = false;
        if (request.isLinkedIntentIdPresent()) {
            linked = bodyId(request.getLinkedIntentId());
            linkChanged = !Objects.equals(linked, log.getLinkedIntentId());
            if (linkChanged) {
                requireIntentOfBusiness(linked, log.getBusinessId());
            }
        }

        // 감사 기록에는 어느 필드를 건드렸는지만 남긴다. 질문과 처리 내용은 넣지 않는다
        List<String> changed = new ArrayList<>();

        if (!request.getStatus().equals(log.getStatus())) {
            log.changeStatus(request.getStatus());
            changed.add("status");
        }
        if (request.isResolutionPresent()) {
            String resolution = request.getResolution() == null
                    ? null : request.getResolution().trim();
            if (!Objects.equals(resolution, log.getResolution())) {
                log.changeResolution(resolution);
                changed.add("resolution");
            }
        }
        if (linkChanged) {
            log.linkIntent(linked);
            changed.add("linkedIntentId");
        }

        // 바뀐 것이 없으면 저장도 감사 기록도 하지 않는다. 같은 값을 다시 보낸 경우다
        if (changed.isEmpty()) {
            return toResponse(log);
        }

        questionLogRepository.saveAndFlush(log);
        auditLogRepository.save(AuditLog.of(log.getBusinessId(), "QUESTION_LOG_UPDATE", "QUESTION_LOG",
                String.valueOf(log.getId()), actorId,
                Map.of("fields", String.join(",", changed))));
        return toResponse(log);
    }

    /**
     * 연결할 의도는 같은 사업의 것이어야 한다. 남의 사업 의도와 없는 의도는 같은 오류로
     * 돌려 존재 여부를 알려 주지 않는다. 내려둔 의도는 허용한다. null은 연결을 푸는 뜻이다.
     */
    private void requireIntentOfBusiness(Long intentId, Long businessId) {
        if (intentId == null) {
            return;
        }
        intentRepository.findById(intentId)
                .filter(i -> i.getBusinessId().equals(businessId))
                .orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                        new ApiException.FieldError("linkedIntentId", "NOT_FOUND",
                                "의도를 찾을 수 없습니다."))));
    }

    /** 쿼리 파라미터와 경로 변수는 400, 요청 본문은 422다(명세 1.3). */
    private Long queryId(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException | NullPointerException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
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

    private Boolean queryBoolean(String value) {
        if (value == null) {
            return null;
        }
        return switch (value.trim()) {
            case "true" -> Boolean.TRUE;
            case "false" -> Boolean.FALSE;
            default -> throw new ApiException(ErrorCode.INVALID_QUERY);
        };
    }

    private String queryStatus(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (!trimmed.equals("OPEN") && !trimmed.equals("RESOLVED")) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        return trimmed;
    }

    private QuestionLogResponse toResponse(QuestionLog l) {
        return new QuestionLogResponse(
                String.valueOf(l.getId()),
                String.valueOf(l.getBusinessId()),
                l.getQuestion(),
                AskResultType.fromDb(l.getResultType()).name(),
                idOrNull(l.getIntentId()),
                l.isNoAnswer(),
                idOrNull(l.getSelectedIntentId()),
                l.getStatus(),
                l.getResolution(),
                idOrNull(l.getLinkedIntentId()),
                l.getCreatedAt(),
                l.getVersion(),
                l.getFeedbackKind());
    }

    private String idOrNull(Long id) {
        return id == null ? null : String.valueOf(id);
    }
}
