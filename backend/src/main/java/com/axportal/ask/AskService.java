package com.axportal.ask;

import com.axportal.ask.NlpSearchClient.IntentHit;
import com.axportal.ask.NlpSearchClient.NlpSearchException;
import com.axportal.ask.NlpSearchClient.PassageHit;
import com.axportal.ask.NlpSearchClient.SearchRequest;
import com.axportal.ask.NlpSearchClient.SearchResult;
import com.axportal.ask.domain.QuestionLog;
import com.axportal.ask.domain.QuestionLog.FeedbackKind;
import com.axportal.ask.domain.QuestionLogCandidate;
import com.axportal.ask.domain.QuestionLogCandidate.PassageReference;
import com.axportal.ask.dto.AskEvaluationResult;
import com.axportal.ask.dto.AskRequest;
import com.axportal.ask.dto.AskResult;
import com.axportal.ask.dto.AskResult.Answer;
import com.axportal.ask.dto.AskResult.Candidate;
import com.axportal.ask.dto.AskResult.Citation;
import com.axportal.ask.dto.AskSelectionRequest;
import com.axportal.ask.dto.NoAnswerResponse;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.BusinessAccessGuard;
import com.axportal.document.DocumentEditions;
import com.axportal.document.DocumentRepository;
import com.axportal.document.domain.Document;
import com.axportal.document.domain.SourceType;
import com.axportal.knowledge.IntentRepository;
import com.axportal.knowledge.QaItemRepository;
import com.axportal.knowledge.domain.Intent;
import com.axportal.knowledge.domain.QaItem;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * ASK01~ASK03 물어보기.
 *
 * NLP는 점수가 붙은 후보만 준다. 무엇을 보여 줄지는 여기서 정하고, 후보가 가리키는
 * 의도와 대상은 매번 현재 DB로 다시 확인한다. NLP 색인은 낡았을 수 있어 내려간 Q&A나
 * 문서, 남의 사업 자료가 그대로 나가면 안 된다(명세 ASK01·ASK02).
 *
 * 분기는 점수 기준 두 개로 나뉜다. 가장 높은 의도가 answer-threshold 이상이면 그 의도의
 * 대상으로 바로 답한다. 그보다 낮아도 candidate-threshold 이상인 의도가 있으면 후보로
 * 보여 준다. 의도가 없으면 passage-threshold 이상인 문서 구절이 있을 때 문서로, 아무것도
 * 없으면 "답 없음"이다.
 *
 * 개인정보가 걸린 질문은 원문 대신 개인정보를 가린 문장만 기록하고 거절한다.
 *
 * ASK01의 NLP 호출은 트랜잭션 밖이다. 선택(ASK02)과 답 없음(ASK03)은 NLP를 부르지
 * 않아 메서드 단위 트랜잭션이다.
 */
@Service
@RequiredArgsConstructor
public class AskService {

    private static final int MAX_CANDIDATES = 3;
    private static final int MAX_CITATIONS = 3;
    private static final int MAX_EXCERPT_LENGTH = 500;
    private static final int MAX_QUESTION_LENGTH = 1000;
    private static final int MAX_VERSION_LENGTH = 100;

    private final QuestionLogRepository logRepository;
    private final QuestionLogCandidateRepository candidateRepository;
    private final IntentRepository intentRepository;
    private final QaItemRepository qaItemRepository;
    private final DocumentRepository documentRepository;
    private final DocumentEditions documentEditions;
    private final NlpSearchClient nlpSearchClient;
    private final SearchableDocumentRepository searchableDocumentRepository;
    private final ActiveExampleRepository activeExampleRepository;
    private final PersonalDataDetector personalDataDetector;
    private final BusinessAccessGuard businessAccessGuard;
    private final TransactionTemplate transactionTemplate;

    private final AskAnswerThreshold answerThreshold;

    /**
     * false이면 점수가 answer-threshold 이상이어도 바로 답하지 않고 후보로 보여 준다.
     * 답 없음 기준이 정해지기 전에 후보 선택과 답 없음 신고 흐름을 검수하려고 둔 임시
     * 스위치다. 기본값은 false다.
     */
    @Value("${app.ask.direct-answers-enabled:false}")
    private boolean directAnswersEnabled;

    /** 이 점수 이상인 의도는 후보로 보여 준다. */
    @Value("${app.ask.candidate-threshold:0.4}")
    private double candidateThreshold;

    /**
     * 이 점수 이상인 문서 구절만 문서 답으로 보여 준다. 벡터 검색은 항상 가장 가까운
     * 구절을 주므로 기준이 없으면 관련 없는 질문에도 구절이 답으로 나간다.
     */
    @Value("${app.ask.passage-threshold:0.4}")
    private double passageThreshold;

    /** 이미 확인한 의도와 그 대상의 현재 모습. */
    private record Resolved(AskResultType type, Answer answer,
                            List<Citation> citations, String screenPath) {
    }

    private record Hit(Intent intent, double score, Resolved resolved) {
    }

    private record Passage(Document document, int page, String excerpt, double score,
                           PassageReference reference) {
    }

    // =====================================================
    // ASK01
    // =====================================================

    public AskResult ask(Long actorId, AskRequest request) {
        Long businessId = bodyId(request.businessId());
        businessAccessGuard.require(actorId, businessId);

        String question = normalizeQuestion(request.question());
        if (personalDataDetector.containsPersonalData(question)) {
            // 답은 하지 않는다. 개인정보를 가린 질문만 답 없음으로 기록해 나중에 관리한다
            recordPersonalDataQuestion(actorId, businessId, question);
            throw new ApiException(ErrorCode.PERSONAL_DATA_DETECTED, List.of(
                    new ApiException.FieldError("question", "PERSONAL_DATA",
                            "개인정보로 보이는 내용을 빼고 다시 입력해 주세요.")));
        }

        // NLP 호출은 트랜잭션 밖에서 한다. 느린 응답이 DB 연결을 붙잡지 않게 하려는 것이다.
        // 호출이 끝난 뒤의 확인과 저장만 한 트랜잭션으로 묶는다
        SearchResult found = search(businessId, question);
        return transactionTemplate.execute(
                status -> answer(actorId, businessId, question, found));
    }

    /**
     * 개인정보가 있는 질문을 가려서 답 없음으로 기록한다. 원문은 저장하지 않는다.
     * 응답은 422로 나가므로, 예외를 던지기 전에 기록을 커밋해 둔다.
     */
    private void recordPersonalDataQuestion(Long actorId, Long businessId, String question) {
        String masked = personalDataDetector.mask(question);
        if (masked.length() > MAX_QUESTION_LENGTH) {
            masked = masked.substring(0, MAX_QUESTION_LENGTH);
            if (Character.isHighSurrogate(masked.charAt(masked.length() - 1))) {
                masked = masked.substring(0, masked.length() - 1);
            }
        }
        String stored = masked;
        transactionTemplate.executeWithoutResult(status -> {
            QuestionLog log = QuestionLog.create(businessId, actorId, stored,
                    AskResultType.NO_ANSWER.dbValue(), null, null, null);
            log.markNoAnswer(FeedbackKind.PRIVACY_REDACTED);
            logRepository.save(log);
        });
    }

    /** 검색 결과를 현재 DB로 확인하고 질문 기록을 저장한다. */
    private AskResult answer(Long actorId, Long businessId, String question,
                             SearchResult found) {
        List<Passage> passages = validPassages(businessId, found.passages());
        List<Hit> hits = validHits(businessId, found.intents(), passages);

        String model = limit(found.modelVersion());
        String content = limit(found.contentVersion());

        if (directAnswersEnabled && !hits.isEmpty()
                && hits.get(0).score() >= answerThreshold.current().answerThreshold()) {
            Hit top = hits.get(0);
            QuestionLog log = logRepository.save(QuestionLog.create(
                    businessId, actorId, question, top.resolved().type().dbValue(),
                    top.intent().getId(), model, content));
            return toResult(log.getId(), top.resolved(), top.intent().getId(),
                    top.score(), List.of());
        }

        List<Hit> candidates = hits.stream()
                .filter(h -> h.score() >= candidateThreshold)
                .limit(MAX_CANDIDATES)
                .toList();
        if (!candidates.isEmpty()) {
            QuestionLog log = logRepository.save(QuestionLog.create(
                    businessId, actorId, question, AskResultType.CANDIDATES.dbValue(),
                    null, model, content));
            List<Candidate> shown = new ArrayList<>();
            for (int i = 0; i < candidates.size(); i++) {
                Hit hit = candidates.get(i);
                BigDecimal score = round4(hit.score());
                List<PassageReference> references = passages.stream()
                        .filter(p -> p.reference() != null && !p.excerpt().isBlank())
                        .filter(p -> hit.resolved().citations().contains(toCitation(p)))
                        .map(Passage::reference)
                        .distinct()
                        .limit(MAX_CITATIONS)
                        .toList();
                candidateRepository.save(QuestionLogCandidate.create(
                        log.getId(), i + 1, hit.intent().getId(), score, references));
                shown.add(new Candidate(String.valueOf(hit.intent().getId()),
                        hit.intent().getName(), score.doubleValue()));
            }
            return new AskResult(String.valueOf(log.getId()), AskResultType.CANDIDATES,
                    shown.get(0).score(), null, null, shown, List.of(), null);
        }

        List<Passage> relevant = passages.stream()
                .filter(p -> p.score() >= passageThreshold)
                .toList();
        if (!relevant.isEmpty()) {
            QuestionLog log = logRepository.save(QuestionLog.create(
                    businessId, actorId, question, AskResultType.DOCUMENTS.dbValue(),
                    null, model, content));
            List<Citation> citations = relevant.stream()
                    .limit(MAX_CITATIONS)
                    .map(this::toCitation)
                    .toList();
            return new AskResult(String.valueOf(log.getId()), AskResultType.DOCUMENTS,
                    round4(relevant.get(0).score()).doubleValue(),
                    null, null, List.of(), citations, null);
        }

        QuestionLog log = QuestionLog.create(
                businessId, actorId, question, AskResultType.NO_ANSWER.dbValue(),
                null, model, content);
        log.markNoAnswer(null);
        logRepository.save(log);
        return new AskResult(String.valueOf(log.getId()), AskResultType.NO_ANSWER,
                0, null, null, List.of(), List.of(), null);
    }

    // =====================================================
    // ASK02
    // =====================================================

    @Transactional
    public AskResult select(Long actorId, String logId, AskSelectionRequest request) {
        QuestionLog log = findOwnLog(actorId, logId);
        businessAccessGuard.require(actorId, log.getBusinessId());
        Long intentId = bodyId(request.intentId());

        QuestionLogCandidate chosen = candidateRepository
                .findByQuestionLogIdOrderByRankNoAsc(log.getId()).stream()
                .filter(c -> c.getIntentId().equals(intentId))
                .findFirst()
                .orElseThrow(() -> fieldError("intentId", "NOT_A_CANDIDATE",
                        "이 질문에 제시한 후보가 아닙니다."));
        // 선택 전 답 없음 신고로 닫힌 질문은 새로 선택할 수 없다.
        // 후보가 없는 질문은 위에서 먼저 거절한다.
        if (log.isNoAnswer() && log.getSelectedIntentId() == null) {
            throw new ApiException(ErrorCode.ASK_ALREADY_HANDLED);
        }
        // 같은 후보를 다시 고르는 것은 같은 결과다. 다른 후보로 바꿀 수는 없다
        if (log.getSelectedIntentId() != null && !log.getSelectedIntentId().equals(intentId)) {
            throw new ApiException(ErrorCode.ASK_ALREADY_HANDLED);
        }

        Intent intent = intentRepository.findById(intentId)
                .orElseThrow(() -> fieldError("intentId", "INACTIVE", "사용할 수 없는 의도입니다."));
        List<Passage> passages = selectedPassages(log.getBusinessId(), chosen);
        Resolved resolved = resolve(intent, log.getBusinessId(), passages)
                .orElseThrow(() -> fieldError("intentId", "INACTIVE", "사용할 수 없는 의도입니다."));

        if (log.getSelectedIntentId() == null) {
            log.select(intentId);
        }
        return toResult(log.getId(), resolved, intentId,
                chosen.getScore().doubleValue(), List.of());
    }

    // =====================================================
    // ASK03
    // =====================================================

    @Transactional
    public NoAnswerResponse noAnswer(Long actorId, String logId) {
        QuestionLog log = findOwnLog(actorId, logId);
        businessAccessGuard.require(actorId, log.getBusinessId());

        if (!log.isNoAnswer()) {
            boolean noCandidateSelected = log.getSelectedIntentId() == null
                    && AskResultType.CANDIDATES.dbValue().equals(log.getResultType());
            log.markNoAnswer(noCandidateSelected
                    ? FeedbackKind.NO_SUITABLE_CANDIDATE : FeedbackKind.ANSWER_NOT_HELPFUL);
        }
        return new NoAnswerResponse(String.valueOf(log.getId()), true, log.getFeedbackKind());
    }

    // =====================================================
    // 검색 결과를 현재 DB로 확인한다
    // =====================================================

    /** 실제 질문과 같은 허용 범위·검색·대상 확인을 사용하되 평가 질문은 로그를 만들지 않는다. */
    public AskEvaluationResult evaluate(Long actorId, AskRequest request) {
        Long businessId = bodyId(request.businessId());
        businessAccessGuard.require(actorId, businessId);
        String question = normalizeQuestion(request.question());
        var thresholds = new AskEvaluationResult.Thresholds(
                directAnswersEnabled, answerThreshold.current().answerThreshold(), candidateThreshold, passageThreshold);
        if (personalDataDetector.containsPersonalData(question)) {
            return new AskEvaluationResult(true, List.of(), null, thresholds);
        }

        SearchResult found;
        try {
            found = search(businessId, question);
        } catch (ApiException e) {
            if (e.getErrorCode() == ErrorCode.PERSONAL_DATA_DETECTED) {
                return new AskEvaluationResult(true, List.of(), null, thresholds);
            }
            throw e;
        }
        return transactionTemplate.execute(status -> {
            List<Passage> passages = validPassages(businessId, found.passages());
            List<AskEvaluationResult.RankedIntent> intents = validHits(businessId, found.intents(), passages)
                    .stream().limit(MAX_CANDIDATES)
                    .map(hit -> new AskEvaluationResult.RankedIntent(
                            hit.intent().getIntentKey(), hit.score(), hit.resolved().type()))
                    .toList();
            return new AskEvaluationResult(false, intents,
                    passages.isEmpty() ? null : passages.getFirst().score(), thresholds);
        });
    }

    private String normalizeQuestion(String value) {
        String question = value.trim();
        if (question.isEmpty() || question.length() > MAX_QUESTION_LENGTH) {
            throw fieldError("question", "INVALID", "질문은 1자 이상 1000자 이하로 입력해 주세요.");
        }
        return question;
    }

    /**
     * NLP에 질문과 검색 범위를 보낸다. 범위는 검색 전에 줄여서 보낸다. 전체에서 상위
     * 후보를 뽑은 뒤에 거르면 허용된 후보가 순위 밖으로 밀려 결과가 빈다. 문서는 같은
     * 사업의 활성 파일 문서 중 색인이 있는 것, 예시는 활성 의도의 활성 예시다.
     */
    private SearchResult search(Long businessId, String question) {
        SearchRequest request = new SearchRequest(businessId, question,
                searchableDocumentRepository.findSearchableIds(businessId),
                activeExampleRepository.findActive(businessId));
        SearchResult result;
        try {
            result = nlpSearchClient.search(request);
        } catch (NlpSearchException e) {
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        }
        if (result == null) {
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        }
        // 점수가 0~1을 벗어나면 저장할 수 없고 믿을 수도 없다. 응답 자체를 실패로 본다
        boolean broken = result.intents().stream().anyMatch(h -> !validScore(h.score()))
                || result.passages().stream().anyMatch(p -> !validScore(p.score()));
        if (broken) {
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE);
        }
        return result;
    }

    private boolean validScore(double score) {
        return !Double.isNaN(score) && score >= 0 && score <= 1;
    }

    /** 점수 내림차순으로, 지금도 쓸 수 있는 의도만 남긴다. */
    private List<Hit> validHits(Long businessId, List<IntentHit> intentHits,
                                List<Passage> passages) {
        List<IntentHit> sorted = intentHits.stream()
                .filter(h -> h.intentId() != null)
                .sorted(Comparator.comparingDouble(IntentHit::score).reversed())
                .toList();
        Map<Long, Intent> intents = intentRepository
                .findAllById(sorted.stream().map(IntentHit::intentId).distinct().toList())
                .stream()
                .collect(Collectors.toMap(Intent::getId, Function.identity()));

        Set<Long> seen = new HashSet<>();
        List<Hit> hits = new ArrayList<>();
        for (IntentHit hit : sorted) {
            Intent intent = intents.get(hit.intentId());
            if (intent == null || !seen.add(intent.getId())) {
                continue;
            }
            resolve(intent, businessId, passages)
                    .ifPresent(r -> hits.add(new Hit(intent, hit.score(), r)));
        }
        return hits;
    }

    /** 점수 내림차순으로, 같은 사업의 활성 문서 구절만 남긴다. */
    private List<Passage> validPassages(Long businessId, List<PassageHit> passageHits) {
        List<PassageHit> sorted = passageHits.stream()
                .filter(p -> p.documentId() != null && p.page() >= 1)
                .sorted(Comparator.comparingDouble(PassageHit::score).reversed())
                .toList();
        Map<Long, Document> documents = documentRepository
                .findAllById(sorted.stream().map(PassageHit::documentId).distinct().toList())
                .stream()
                .collect(Collectors.toMap(Document::getId, Function.identity()));
        Map<Long, DocumentEditions.State> editionStates = documentEditions.states(documents.keySet());

        List<Passage> passages = new ArrayList<>();
        for (PassageHit hit : sorted) {
            Document document = documents.get(hit.documentId());
            DocumentEditions.State state = editionStates.get(hit.documentId());
            if (usable(document, businessId) && (state == null || state == DocumentEditions.State.CURRENT)) {
                Long indexVersionId = hit.indexVersionId();
                if (indexVersionId != null && (!indexVersionId.equals(document.getCurrentIndexVersionId())
                        || document.getSourceType() != SourceType.FILE
                        || document.getFileRemovedAt() != null)) {
                    continue;
                }
                PassageReference reference = indexVersionId != null && hit.chunkNo() != null
                        && hit.chunkNo() > 0
                        ? new PassageReference(document.getId(), indexVersionId, hit.page(), hit.chunkNo())
                        : null;
                passages.add(new Passage(document, hit.page(),
                        abbreviate(hit.excerpt()), hit.score(), reference));
            }
        }
        return passages;
    }

    private List<Passage> selectedPassages(Long businessId, QuestionLogCandidate candidate) {
        List<Passage> passages = new ArrayList<>();
        for (PassageReference ref : candidate.getPassageReferences()) {
            Document document = documentRepository.findById(ref.documentId()).orElse(null);
            if (!usable(document, businessId)
                    || !Long.valueOf(ref.indexVersionId()).equals(document.getCurrentIndexVersionId())) {
                continue;
            }
            searchableDocumentRepository.findCurrentExcerpt(businessId, ref.documentId(),
                            ref.indexVersionId(), ref.page(), ref.chunkNo())
                    .ifPresent(excerpt -> passages.add(new Passage(
                            document, ref.page(), abbreviate(excerpt), 0, ref)));
        }
        return passages;
    }

    /**
     * 의도의 대상을 지금 DB로 확인하고 보여 줄 모습을 만든다.
     *
     * 의도나 대상이 내려갔거나 다른 사업 것이면 비어 있다. Q&A의 근거 문서가 내려가
     * 있으면 답은 주되 근거만 뺀다. 답변 자체는 쓸 수 있기 때문이다.
     */
    private Optional<Resolved> resolve(Intent intent, Long businessId, List<Passage> passages) {
        if (!intent.isActive() || !intent.getBusinessId().equals(businessId)) {
            return Optional.empty();
        }
        return switch (intent.getTargetType()) {
            case QA -> resolveQa(intent, businessId, passages);
            case DOC -> resolveDocument(intent, businessId, passages);
            case SCREEN -> Optional.ofNullable(intent.getTargetScreenPath())
                    .map(path -> new Resolved(AskResultType.SCREEN, null, List.of(), path));
        };
    }

    private Optional<Resolved> resolveQa(Intent intent, Long businessId, List<Passage> passages) {
        if (intent.getTargetQaId() == null) {
            return Optional.empty();
        }
        QaItem qa = qaItemRepository.findById(intent.getTargetQaId()).orElse(null);
        if (qa == null || !qa.isActive() || !qa.getBusinessId().equals(businessId)) {
            return Optional.empty();
        }
        List<Citation> citations = List.of();
        if (qa.getDocumentId() != null) {
            Document document = documentRepository.findById(qa.getDocumentId()).orElse(null);
            if (document != null && !documentEditions.current(document)) {
                return Optional.empty();
            }
            if (qa.getPageNo() != null && usable(document, businessId)) {
                int page = qa.getPageNo();
                String excerpt = passages.stream()
                        .filter(p -> p.document().getId().equals(document.getId())
                                && p.page() == page)
                        .map(Passage::excerpt)
                        .findFirst()
                        .orElse("");
                citations = List.of(citation(document, page, excerpt));
            }
        }
        return Optional.of(new Resolved(AskResultType.ANSWER,
                new Answer(String.valueOf(qa.getId()), qa.getAnswer()), citations, null));
    }

    private Optional<Resolved> resolveDocument(Intent intent, Long businessId,
                                               List<Passage> passages) {
        if (intent.getTargetDocumentId() == null) {
            return Optional.empty();
        }
        Document document = documentRepository.findById(intent.getTargetDocumentId())
                .orElse(null);
        if (!usable(document, businessId) || !documentEditions.current(document)) {
            return Optional.empty();
        }
        List<Citation> citations = passages.stream()
                .filter(p -> p.document().getId().equals(document.getId()))
                .limit(MAX_CITATIONS)
                .map(this::toCitation)
                .collect(Collectors.toCollection(ArrayList::new));
        // 검색이 그 문서의 구절을 주지 않았으면 문서의 첫 쪽을 가리킨다
        if (citations.isEmpty()) {
            citations.add(citation(document, 1, ""));
        }
        return Optional.of(new Resolved(AskResultType.DOCUMENTS, null, citations, null));
    }

    private boolean usable(Document document, Long businessId) {
        return document != null && document.isActive()
                && document.getBusinessId().equals(businessId);
    }

    // =====================================================
    // 도우미
    // =====================================================

    private AskResult toResult(Long logId, Resolved resolved, Long intentId,
                               double confidence, List<Candidate> candidates) {
        return new AskResult(String.valueOf(logId), resolved.type(),
                round4(confidence).doubleValue(), String.valueOf(intentId),
                resolved.answer(), candidates, resolved.citations(), resolved.screenPath());
    }

    private Citation toCitation(Passage passage) {
        return citation(passage.document(), passage.page(), passage.excerpt());
    }

    private Citation citation(Document document, int page, String excerpt) {
        Integer fileVersion = document.getSourceType() == SourceType.FILE
                && document.getFileRemovedAt() == null ? document.getFileVersion() : null;
        return new Citation(String.valueOf(document.getId()), document.getTitle(),
                page, excerpt, fileVersion);
    }

    /**
     * 다른 사람의 질문은 있는지조차 알리지 않는다.
     * 행에 쓰기 잠금을 걸어 같은 질문의 동시 요청을 줄 세운다. 두 번째 요청은 첫 번째가
     * 끝난 뒤의 상태를 보므로 중복 호출은 같은 결과가 되고 VERSION_CONFLICT가 나가지 않는다.
     */
    private QuestionLog findOwnLog(Long actorId, String logId) {
        QuestionLog log = logRepository.findByIdForUpdate(pathId(logId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        if (!log.getUserId().equals(actorId)) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        return log;
    }

    /** question_log_candidates.score가 numeric(5,4)라 소수 넷째 자리까지 맞춘다. */
    private BigDecimal round4(double score) {
        return BigDecimal.valueOf(score).setScale(4, RoundingMode.HALF_UP);
    }

    private String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        String trimmed = text.trim();
        return trimmed.length() <= MAX_EXCERPT_LENGTH
                ? trimmed : trimmed.substring(0, MAX_EXCERPT_LENGTH);
    }

    private String limit(String version) {
        if (version == null) {
            return null;
        }
        return version.length() <= MAX_VERSION_LENGTH
                ? version : version.substring(0, MAX_VERSION_LENGTH);
    }

    private ApiException fieldError(String field, String code, String message) {
        return new ApiException(ErrorCode.VALIDATION_ERROR,
                List.of(new ApiException.FieldError(field, code, message)));
    }

    private Long pathId(String value) {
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
}
