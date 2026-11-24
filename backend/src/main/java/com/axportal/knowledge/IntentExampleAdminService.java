package com.axportal.knowledge;

import com.axportal.common.audit.AuditLog;
import com.axportal.common.audit.AuditLogRepository;
import com.axportal.common.dto.PageResponse;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.AdminGuard;
import com.axportal.knowledge.NlpKnowledgeClient.ExampleIndexEntry;
import com.axportal.knowledge.NlpKnowledgeClient.NlpKnowledgeException;
import com.axportal.knowledge.domain.Intent;
import com.axportal.knowledge.domain.IntentExample;
import com.axportal.knowledge.dto.ExamplePatchRequest;
import com.axportal.knowledge.dto.ExampleResponse;
import com.axportal.knowledge.dto.ExampleWriteRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * NLP04~NLP06. 의도 예시 질문의 조회와 등록·수정. 전부 관리자 전용이다.
 *
 * 삭제 API는 없다. active=false로 내린다.
 *
 * 저장과 검색 색인은 한 트랜잭션이다. 명세 NLP05가 "등록 성공은 검색 가능까지 반영된
 * 상태"이고 색인에 실패하면 성공으로 표시하지 않는다고 정했다. 실패하면 저장도 되돌리고
 * 503으로 알린다. NLP에는 반영됐는데 이쪽 커밋이 실패하는 경우는 남는다. 색인이 upsert라
 * 같은 요청을 다시 보내면 맞춰진다.
 *
 * 중복은 같은 의도 안에서 문장이 같을 때다. 앞뒤 공백만 지우고 대소문자는 구분한다.
 * V1의 유일 제약(intent_id, question)과 같은 기준이다. 비활성 예시와 같은 문장도
 * 중복이다. 새로 만들지 말고 되살리는 것이 맞다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class IntentExampleAdminService {

    private final IntentExampleRepository exampleRepository;
    private final IntentRepository intentRepository;
    private final AuditLogRepository auditLogRepository;
    private final NlpKnowledgeClient nlpKnowledgeClient;
    private final ExampleIndexPreparer examplePreparer;
    private final AdminGuard adminGuard;

    private static final int MAX_PAGE_SIZE = 100;

    /** NLP04 목록. */
    @Transactional(readOnly = true)
    public PageResponse<ExampleResponse> list(Long actorId, String intentId, int page, int size) {
        adminGuard.require(actorId);
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        Intent intent = findIntent(intentId);

        Page<IntentExample> found = exampleRepository.findByIntentIdOrderByIdAsc(
                intent.getId(), PageRequest.of(page - 1, size));
        return PageResponse.of(found, found.getContent().stream()
                .map(this::toResponse)
                .toList());
    }

    /** NLP05 등록. */
    public ExampleResponse create(Long actorId, String intentId, ExampleWriteRequest request) {
        adminGuard.require(actorId);

        Intent intent = findIntent(intentId);
        // 내려둔 의도에는 새로 붙이지 않는다. 의도를 내릴 때 기존 예시는 건드리지 않는다
        if (!intent.isActive()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                    new ApiException.FieldError("intentId", "INACTIVE",
                            "사용하지 않는 의도입니다.")));
        }

        String question = request.question().trim();
        if (exampleRepository.existsByIntentIdAndQuestion(intent.getId(), question)) {
            throw new ApiException(ErrorCode.EXAMPLE_EXISTS);
        }

        IntentExample example = IntentExample.create(intent.getId(), question);
        try {
            exampleRepository.saveAndFlush(example);
        } catch (DataIntegrityViolationException e) {
            // 중복은 위에서 봤고 의도도 읽었다. 남는 것은 같은 문장을 동시에 넣은 경우뿐이다
            throw new ApiException(ErrorCode.EXAMPLE_EXISTS);
        }

        syncIndex(example, intent);
        auditLogRepository.save(AuditLog.of(intent.getBusinessId(), "EXAMPLE_CREATE", "INTENT_EXAMPLE",
                String.valueOf(example.getId()), actorId));
        return toResponse(example);
    }

    /** NLP06 수정. 보내지 않은 필드는 그대로 둔다. */
    public ExampleResponse update(Long actorId, String exampleId, ExamplePatchRequest request) {
        adminGuard.require(actorId);

        IntentExample example = exampleRepository.findById(pathId(exampleId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        if (example.getVersion() != request.version()) {
            throw new ApiException(ErrorCode.VERSION_CONFLICT);
        }

        // 감사 기록에는 어느 필드를 건드렸는지만 남긴다. 질문 문장은 넣지 않는다
        List<String> changed = new ArrayList<>();

        if (request.question() != null) {
            String question = request.question().trim();
            if (!question.equals(example.getQuestion())) {
                if (exampleRepository.existsByIntentIdAndQuestionAndIdNot(
                        example.getIntentId(), question, example.getId())) {
                    throw new ApiException(ErrorCode.EXAMPLE_EXISTS);
                }
                example.changeQuestion(question);
                changed.add("question");
            }
        }
        if (request.active() != null && request.active() != example.isActive()) {
            example.changeActive(request.active());
            changed.add("active");
        }

        // 바뀐 것이 없으면 저장도 색인도 감사 기록도 하지 않는다
        if (changed.isEmpty()) {
            return toResponse(example);
        }

        try {
            exampleRepository.saveAndFlush(example);
        } catch (DataIntegrityViolationException e) {
            // 중복은 위에서 봤다. 남는 것은 같은 문장으로 동시에 바꾼 경우뿐이다
            throw new ApiException(ErrorCode.EXAMPLE_EXISTS);
        }

        Intent intent = intentRepository.findById(example.getIntentId())
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        syncIndex(example, intent);
        auditLogRepository.save(AuditLog.of(intent.getBusinessId(), "EXAMPLE_UPDATE", "INTENT_EXAMPLE",
                String.valueOf(example.getId()), actorId,
                Map.of("fields", String.join(",", changed))));
        return toResponse(example);
    }

    /**
     * 검색 색인에 맞춘다. 실패하면 503으로 올려 저장을 되돌린다.
     * 의도가 비활성이면 예시가 활성이어도 비활성으로 보낸다. 그래야 내려둔 의도로 질문이 분류되지 않는다.
     */
    private void syncIndex(IntentExample example, Intent intent) {
        try {
            nlpKnowledgeClient.syncExample(new ExampleIndexEntry(
                    example.getId(), example.getIntentId(), intent.getBusinessId(),
                    example.getQuestion(), example.isActive() && intent.isActive()));
        } catch (NlpKnowledgeException e) {
            log.warn("예시 색인에 실패했습니다. id={}", example.getId(), e);
            throw new ApiException(ErrorCode.INDEX_UPDATE_FAILED);
        }
        // NLP 검색은 사업의 활성 예시 전체를 미리 받아 둔다. 바뀐 한 건이 아니라 전체 목록을 보낸다
        examplePreparer.prepare(intent.getBusinessId());
    }

    private Intent findIntent(String intentId) {
        return intentRepository.findById(pathId(intentId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }

    /** 경로 변수는 형식이 틀리면 400이다(명세 1.3). */
    private Long pathId(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }

    private ExampleResponse toResponse(IntentExample e) {
        return new ExampleResponse(
                String.valueOf(e.getId()),
                String.valueOf(e.getIntentId()),
                e.getQuestion(),
                e.isActive(),
                e.getVersion());
    }
}