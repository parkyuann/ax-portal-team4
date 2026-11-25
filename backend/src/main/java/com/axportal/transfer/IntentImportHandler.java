package com.axportal.transfer;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.document.domain.Document;
import com.axportal.knowledge.IntentAdminService;
import com.axportal.knowledge.IntentExampleAdminService;
import com.axportal.knowledge.IntentExampleRepository;
import com.axportal.knowledge.IntentRepository;
import com.axportal.knowledge.QaItemRepository;
import com.axportal.knowledge.domain.Intent;
import com.axportal.knowledge.domain.IntentExample;
import com.axportal.knowledge.domain.IntentTargetType;
import com.axportal.knowledge.domain.QaItem;
import com.axportal.knowledge.dto.ExamplePatchRequest;
import com.axportal.knowledge.dto.ExampleResponse;
import com.axportal.knowledge.dto.ExampleWriteRequest;
import com.axportal.knowledge.dto.IntentPatchRequest;
import com.axportal.knowledge.dto.IntentResponse;
import com.axportal.knowledge.dto.IntentWriteRequest;
import com.axportal.lookup.BusinessRepository;
import com.axportal.lookup.domain.Business;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * intents 가져오기. 내보내기(IMP05)의 레코드는 businessCode, code, name, targetType,
 * targetQaKey, targetScreenPath 또는 targetDocumentSha256, active, examples([{question, active}])다.
 *
 * 사업코드와 코드로 기존 의도를 찾는다. 문서 대상(DOC)은 같은 사업의 고유 PDF 해시로 다시 연결한다.
 * 예시 질문은 질문 문장으로 기존 예시와 견준다. 파일에 없는 예시와 의도는 건드리지 않는다.
 * 행 키는 사업마다 같은 코드가 있을 수 있어 "사업코드/코드"다.
 */
@Component
@RequiredArgsConstructor
public class IntentImportHandler implements SettingsKindHandler {

    private static final Set<String> FIELDS = Set.of("businessCode", "code", "name", "targetType",
            "targetQaKey", "targetScreenPath", "targetDocumentSha256", "active", "examples");
    private static final Set<String> EXAMPLE_FIELDS = Set.of("question", "active");
    private static final int MAX_CODE = 100;
    private static final int MAX_NAME = 200;
    private static final int MAX_PATH = 500;
    private static final int MAX_QUESTION = 1000;

    private final BusinessRepository businessRepository;
    private final IntentRepository intentRepository;
    private final IntentExampleRepository exampleRepository;
    private final QaItemRepository qaItemRepository;
    private final IntentAdminService intentAdminService;
    private final IntentExampleAdminService exampleAdminService;
    private final TransferDocumentReference documentReferences;

    private record ExampleIn(String question, boolean active) {
    }

    private record Parsed(Business business, String code, String name, IntentTargetType type,
                          String targetKey, Boolean active, List<ExampleIn> examples) {
    }

    private record Context(Map<String, Intent> intents, Map<Long, List<IntentExample>> examples,
                           Map<String, QaItem> qaByKey, Map<Long, String> qaKeyById,
                           Map<String, List<Document>> documentsByHash) {
    }

    @Override
    public ImportKind kind() {
        return ImportKind.INTENTS;
    }

    // ---- 계획 ----

    @Override
    public SettingsImportPlan plan(Long actorId, List<Map<String, Object>> records) {
        Map<String, Business> businesses = businessRepository.findAll().stream()
                .collect(Collectors.toMap(Business::getCode, b -> b, (a, b) -> a));
        int size = records.size();
        Parsed[] parsed = new Parsed[size];
        List<List<ImportDtos.Issue>> issues = new ArrayList<>(size);
        Map<String, Integer> occurrences = new HashMap<>();

        for (int i = 0; i < size; i++) {
            List<ImportDtos.Issue> found = new ArrayList<>();
            parsed[i] = parse(records.get(i), businesses, found);
            issues.add(found);
            if (parsed[i].business() != null && parsed[i].code() != null) {
                occurrences.merge(rowKey(parsed[i]), 1, Integer::sum);
            }
        }
        for (int i = 0; i < size; i++) {
            if (parsed[i].business() != null && parsed[i].code() != null
                    && occurrences.get(rowKey(parsed[i])) > 1) {
                issues.get(i).add(new ImportDtos.Issue("code", "DUPLICATE",
                        "파일에 같은 사업·코드가 여러 번 있습니다."));
            }
        }

        Map<Long, Context> contexts = new HashMap<>();
        List<SettingsImportPlan.Row> rows = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            Parsed p = parsed[i];
            Context context = p.business() == null ? null
                    : contexts.computeIfAbsent(p.business().getId(), this::contextOf);
            rows.add(row(i + 2, p, issues.get(i), context));
        }
        return SettingsImportPlan.of(rows);
    }

    private SettingsImportPlan.Row row(int rowNumber, Parsed p, List<ImportDtos.Issue> issues,
                                       Context context) {
        String key = p.business() == null || p.code() == null ? null : rowKey(p);
        if (!issues.isEmpty()) {
            return error(rowNumber, key, issues);
        }

        Intent intent = context.intents().get(p.code());
        Document document = p.type() == IntentTargetType.DOC
                ? documentReferences.resolve(context.documentsByHash(), p.targetKey(), "targetDocumentSha256", issues)
                : null;
        if (!issues.isEmpty()) {
            return error(rowNumber, key, issues);
        }
        String targetKey = document == null ? p.targetKey() : String.valueOf(document.getId());
        // 기존 의도의 대상이 그대로면 서비스처럼 활성 여부를 다시 검사하지 않는다
        boolean sameTarget = intent != null && intent.getTargetType() == p.type()
                && targetKey.equals(targetKeyOf(intent, context));
        if (!sameTarget) {
            List<ImportDtos.Issue> targetIssues = checkTarget(p, context, document);
            if (!targetIssues.isEmpty()) {
                return error(rowNumber, key, targetIssues);
            }
        }

        List<Map<String, Object>> fileExamples = p.examples().stream()
                .map(e -> example(e.question(), e.active())).toList();
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("businessId", p.business().getId());
        values.put("code", p.code());
        values.put("name", p.name());
        values.put("targetType", p.type().name());
        values.put("targetKey", targetKey);
        TransferDocumentReference.addResolvedValues(values, document);
        values.put("active", p.active());
        values.put("examples", fileExamples);
        String targetField = switch (p.type()) {
            case QA -> "targetQaKey";
            case SCREEN -> "targetScreenPath";
            case DOC -> "targetDocumentId";
        };
        String documentFingerprint = TransferDocumentReference.fingerprint(document);

        if (intent == null) {
            if (!p.business().isActive()) {
                return error(rowNumber, key, List.of(new ImportDtos.Issue("businessCode",
                        "INACTIVE", "사용하지 않는 사업에는 추가할 수 없습니다.")));
            }
            return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.ADD, key,
                    List.of(new ImportDtos.Change("code", null, p.code()),
                            new ImportDtos.Change("name", null, p.name()),
                            new ImportDtos.Change("targetType", null, p.type().name()),
                            new ImportDtos.Change(targetField, null, targetKey),
                            new ImportDtos.Change("active", null, p.active() == null || p.active()),
                            new ImportDtos.Change("examples", null, fileExamples)),
                    List.of(), List.of(), values, null, "add|" + p.business().getId() + documentFingerprint);
        }

        List<IntentExample> existing = context.examples().getOrDefault(intent.getId(), List.of());
        Map<String, Boolean> wanted = new HashMap<>();
        p.examples().forEach(e -> wanted.put(e.question(), e.active()));
        Set<String> existingQuestions = existing.stream()
                .map(IntentExample::getQuestion).collect(Collectors.toSet());
        List<Map<String, Object>> before = new ArrayList<>();
        List<Map<String, Object>> after = new ArrayList<>();
        boolean examplesChanged = false;
        boolean newExamples = false;
        for (IntentExample e : existing) {
            before.add(example(e.getQuestion(), e.isActive()));
            boolean next = wanted.getOrDefault(e.getQuestion(), e.isActive());
            after.add(example(e.getQuestion(), next));
            if (next != e.isActive()) {
                examplesChanged = true;
            }
        }
        for (ExampleIn e : p.examples()) {
            if (!existingQuestions.contains(e.question())) {
                after.add(example(e.question(), e.active()));
                examplesChanged = true;
                newExamples = true;
            }
        }

        boolean finalActive = p.active() != null ? p.active() : intent.isActive();
        if (newExamples && !finalActive && !intent.isActive()) {
            return error(rowNumber, key, List.of(new ImportDtos.Issue("examples", "INTENT_INACTIVE",
                    "사용하지 않는 의도에는 예시를 추가할 수 없습니다.")));
        }

        List<ImportDtos.Change> changes = new ArrayList<>();
        if (!p.name().equals(intent.getName())) {
            changes.add(new ImportDtos.Change("name", intent.getName(), p.name()));
        }
        if (intent.getTargetType() != p.type()) {
            changes.add(new ImportDtos.Change("targetType", intent.getTargetType().name(), p.type().name()));
        }
        if (!sameTarget) {
            changes.add(new ImportDtos.Change(targetField, targetKeyOf(intent, context), targetKey));
        }
        if (p.active() != null && p.active() != intent.isActive()) {
            changes.add(new ImportDtos.Change("active", intent.isActive(), p.active()));
        }
        if (examplesChanged) {
            changes.add(new ImportDtos.Change("examples", before, after));
        }

        String fingerprint = intent.getId() + "|" + intent.getVersion() + "|" + existing.stream()
                .map(e -> e.getId() + ":" + e.getVersion() + ":" + e.isActive())
                .collect(Collectors.joining(",")) + documentFingerprint;
        if (changes.isEmpty()) {
            return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.UNCHANGED, key,
                    List.of(), List.of(), List.of(), values, intent.getId(), "same|" + fingerprint);
        }
        return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.CHANGE, key, changes,
                List.of(), List.of(), values, intent.getId(), "change|" + fingerprint);
    }

    private List<ImportDtos.Issue> checkTarget(Parsed p, Context context, Document document) {
        if (document != null) {
            return document.isActive() ? List.of() : List.of(new ImportDtos.Issue(
                    "targetDocumentSha256", "INACTIVE_DOCUMENT", "사용하지 않는 문서입니다."));
        }
        if (p.type() == IntentTargetType.QA) {
            QaItem qa = context.qaByKey().get(p.targetKey());
            if (qa == null) {
                return List.of(new ImportDtos.Issue("targetQaKey", "NOT_FOUND",
                        "같은 사업의 Q&A를 찾을 수 없습니다."));
            }
            if (!qa.isActive()) {
                return List.of(new ImportDtos.Issue("targetQaKey", "INACTIVE",
                        "사용하지 않는 Q&A입니다."));
            }
            return List.of();
        }
        try {
            intentAdminService.checkScreenPath(p.targetKey());
        } catch (ApiException e) {
            return List.of(new ImportDtos.Issue("targetScreenPath", "INVALID",
                    "내부 화면 경로로 쓸 수 없습니다."));
        }
        return List.of();
    }

    private static String targetKeyOf(Intent intent, Context context) {
        return switch (intent.getTargetType()) {
            case QA -> context.qaKeyById().get(intent.getTargetQaId());
            case SCREEN -> intent.getTargetScreenPath();
            case DOC -> String.valueOf(intent.getTargetDocumentId());
        };
    }

    private Context contextOf(Long businessId) {
        Map<String, Intent> intents = intentRepository.findByBusinessIdOrderByIdAsc(businessId).stream()
                .collect(Collectors.toMap(Intent::getIntentKey, i -> i, (a, b) -> a));
        Map<Long, List<IntentExample>> examples = intents.isEmpty() ? Map.of()
                : exampleRepository.findByIntentIdInOrderByIdAsc(
                                intents.values().stream().map(Intent::getId).toList()).stream()
                        .collect(Collectors.groupingBy(IntentExample::getIntentId));
        List<QaItem> qaItems = qaItemRepository.findByBusinessIdOrderByIdAsc(businessId);
        Map<String, QaItem> qaByKey = qaItems.stream()
                .collect(Collectors.toMap(QaItem::getQaKey, q -> q, (a, b) -> a));
        Map<Long, String> qaKeyById = qaItems.stream()
                .collect(Collectors.toMap(QaItem::getId, QaItem::getQaKey, (a, b) -> a));
        return new Context(intents, examples, qaByKey, qaKeyById, documentReferences.byHash(businessId));
    }

    private static String rowKey(Parsed p) {
        return p.business().getCode() + "/" + p.code();
    }

    private static Map<String, Object> example(String question, boolean active) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("question", question);
        map.put("active", active);
        return map;
    }

    private static SettingsImportPlan.Row error(int rowNumber, String key,
                                                List<ImportDtos.Issue> issues) {
        String codes = issues.stream().map(ImportDtos.Issue::code).collect(Collectors.joining(","));
        return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.ERROR, key,
                List.of(), issues, List.of(), Map.of(), null, "error|" + codes);
    }

    // ---- 레코드 읽기 ----

    private Parsed parse(Map<String, Object> record, Map<String, Business> businesses,
                         List<ImportDtos.Issue> issues) {
        for (String field : record.keySet()) {
            if (!FIELDS.contains(field)) {
                issues.add(new ImportDtos.Issue(field, "UNKNOWN_FIELD", "알 수 없는 필드입니다."));
            }
        }
        Business business = null;
        Object rawBusiness = record.get("businessCode");
        if (!(rawBusiness instanceof String code) || code.isBlank()) {
            issues.add(new ImportDtos.Issue("businessCode", "REQUIRED", "businessCode가 필요합니다."));
        } else {
            business = businesses.get(code.trim());
            if (business == null) {
                issues.add(new ImportDtos.Issue("businessCode", "NOT_FOUND", "사업을 찾을 수 없습니다."));
            }
        }
        String code = text(record.get("code"), "code", MAX_CODE, issues);
        if (code != null) {
            code = code.toUpperCase(Locale.ROOT);
        }
        String name = text(record.get("name"), "name", MAX_NAME, issues);

        IntentTargetType type = parseType(record.get("targetType"), issues);
        String targetKey = null;
        Object qaKey = record.get("targetQaKey");
        Object path = record.get("targetScreenPath");
        Object documentHash = record.get("targetDocumentSha256");
        if (documentHash != null && (type == IntentTargetType.QA || type == IntentTargetType.SCREEN)) {
            issues.add(new ImportDtos.Issue("targetDocumentSha256", "NOT_APPLICABLE",
                    "문서 대상 의도에만 쓸 수 있습니다."));
        }
        if (type == IntentTargetType.QA) {
            targetKey = text(qaKey, "targetQaKey", MAX_CODE, issues);
            if (targetKey != null) {
                targetKey = targetKey.toUpperCase(Locale.ROOT);
            }
            if (path != null) {
                issues.add(new ImportDtos.Issue("targetScreenPath", "NOT_APPLICABLE",
                        "Q&A 대상 의도에는 쓸 수 없습니다."));
            }
        } else if (type == IntentTargetType.SCREEN) {
            targetKey = text(path, "targetScreenPath", MAX_PATH, issues);
            if (qaKey != null) {
                issues.add(new ImportDtos.Issue("targetQaKey", "NOT_APPLICABLE",
                        "화면 대상 의도에는 쓸 수 없습니다."));
            }
        } else if (type == IntentTargetType.DOC) {
            targetKey = text(documentHash, "targetDocumentSha256", 64, issues);
            if (qaKey != null || path != null) {
                issues.add(new ImportDtos.Issue("targetType", "NOT_APPLICABLE",
                        "문서 대상 의도에는 Q&A나 화면 대상을 지정할 수 없습니다."));
            }
        }

        Boolean active = null;
        Object rawActive = record.get("active");
        if (rawActive != null && !(rawActive instanceof Boolean)) {
            issues.add(new ImportDtos.Issue("active", "INVALID", "active는 true 또는 false여야 합니다."));
        } else {
            active = (Boolean) rawActive;
        }
        return new Parsed(business, code, name, type, targetKey, active,
                parseExamples(record.get("examples"), issues));
    }

    private static IntentTargetType parseType(Object raw, List<ImportDtos.Issue> issues) {
        if (!(raw instanceof String text) || text.isBlank()) {
            issues.add(new ImportDtos.Issue("targetType", "REQUIRED", "targetType이 필요합니다."));
            return null;
        }
        if ("DOC".equals(text)) {
            return IntentTargetType.DOC;
        }
        if ("QA".equals(text)) {
            return IntentTargetType.QA;
        }
        if ("SCREEN".equals(text)) {
            return IntentTargetType.SCREEN;
        }
        issues.add(new ImportDtos.Issue("targetType", "INVALID", "targetType은 QA, SCREEN 또는 DOC이어야 합니다."));
        return null;
    }

    private static List<ExampleIn> parseExamples(Object raw, List<ImportDtos.Issue> issues) {
        if (raw == null) {
            return List.of();
        }
        if (!(raw instanceof List<?> list)) {
            issues.add(new ImportDtos.Issue("examples", "INVALID", "examples는 배열이어야 합니다."));
            return List.of();
        }
        List<ExampleIn> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> map)) {
                issues.add(new ImportDtos.Issue("examples", "INVALID", "예시는 객체여야 합니다."));
                continue;
            }
            for (Object field : map.keySet()) {
                if (!EXAMPLE_FIELDS.contains(field)) {
                    issues.add(new ImportDtos.Issue("examples", "UNKNOWN_FIELD",
                            "예시에 알 수 없는 필드가 있습니다: " + field));
                }
            }
            String question = text(map.get("question"), "examples", MAX_QUESTION, issues);
            Object rawActive = map.get("active");
            if (rawActive != null && !(rawActive instanceof Boolean)) {
                issues.add(new ImportDtos.Issue("examples", "INVALID", "예시의 active는 true 또는 false여야 합니다."));
                continue;
            }
            if (question == null) {
                continue;
            }
            if (!seen.add(question)) {
                issues.add(new ImportDtos.Issue("examples", "DUPLICATE", "같은 예시 질문이 여러 번 있습니다."));
                continue;
            }
            out.add(new ExampleIn(question, rawActive == null || (Boolean) rawActive));
        }
        return out;
    }

    private static String text(Object raw, String field, int max, List<ImportDtos.Issue> issues) {
        if (!(raw instanceof String text) || text.isBlank()) {
            issues.add(new ImportDtos.Issue(field, "REQUIRED", field + "이(가) 필요합니다."));
            return null;
        }
        String value = text.trim();
        if (value.length() > max) {
            issues.add(new ImportDtos.Issue(field, "TOO_LONG", max + "자 이하여야 합니다."));
            return null;
        }
        return value;
    }

    // ---- 적용 ----

    @Override
    public Applied apply(Long actorId, SettingsImportPlan plan, Set<String> keepKeys) {
        int added = 0;
        int changed = 0;
        for (SettingsImportPlan.Row row : plan.rows()) {
            if (row.status() == ImportRowStatus.ADD) {
                documentReferences.lockReference(row.values());
                add(actorId, row.values());
                added++;
            } else if (row.status() == ImportRowStatus.CHANGE && !keepKeys.contains(row.key())) {
                documentReferences.lockReference(row.values());
                change(actorId, row);
                changed++;
            }
        }
        return new Applied(added, changed);
    }

    /** 서비스가 비활성 의도에는 예시를 못 붙이므로 활성으로 만들고 예시를 붙인 뒤 필요하면 끈다. */
    private void add(Long actorId, Map<String, Object> values) {
        IntentResponse created = intentAdminService.create(actorId, new IntentWriteRequest(
                String.valueOf(values.get("businessId")), (String) values.get("code"),
                (String) values.get("name"), targetType(values), (String) values.get("targetKey"), true));
        addExamples(actorId, created.id(), List.of(), examplesOf(values));
        if (Boolean.FALSE.equals(values.get("active"))) {
            patchIntent(actorId, Long.valueOf(created.id()), values);
        }
    }

    private void change(Long actorId, SettingsImportPlan.Row row) {
        Map<String, Object> values = row.values();
        Intent intent = intentRepository.findById(row.existingId())
                .orElseThrow(() -> new ApiException(ErrorCode.PREVIEW_STALE));
        boolean finalActive = values.get("active") != null
                ? (Boolean) values.get("active") : intent.isActive();
        List<IntentExample> existing =
                exampleRepository.findByIntentIdInOrderByIdAsc(List.of(intent.getId()));
        if (finalActive) {
            patchIntent(actorId, intent.getId(), values);
            addExamples(actorId, String.valueOf(intent.getId()), existing, examplesOf(values));
        } else {
            addExamples(actorId, String.valueOf(intent.getId()), existing, examplesOf(values));
            patchIntent(actorId, intent.getId(), values);
        }
    }

    private void patchIntent(Long actorId, Long intentId, Map<String, Object> values) {
        // 앞선 호출이 색인 상태 등으로 version을 올렸을 수 있어 그때그때 읽는다
        int version = intentRepository.findById(intentId)
                .orElseThrow(() -> new ApiException(ErrorCode.PREVIEW_STALE)).getVersion();
        intentAdminService.update(actorId, String.valueOf(intentId), new IntentPatchRequest(
                (String) values.get("name"), targetType(values), (String) values.get("targetKey"),
                (Boolean) values.get("active"), version));
    }

    private void addExamples(Long actorId, String intentId, List<IntentExample> existing,
                             List<Map<String, Object>> wanted) {
        Map<String, IntentExample> byQuestion = existing.stream()
                .collect(Collectors.toMap(IntentExample::getQuestion, e -> e, (a, b) -> a));
        for (Map<String, Object> example : wanted) {
            String question = (String) example.get("question");
            boolean active = (Boolean) example.get("active");
            IntentExample found = byQuestion.get(question);
            if (found == null) {
                ExampleResponse created = exampleAdminService.create(
                        actorId, intentId, new ExampleWriteRequest(question));
                if (!active) {
                    exampleAdminService.update(actorId, created.id(),
                            new ExamplePatchRequest(null, false, created.version()));
                }
            } else if (found.isActive() != active) {
                exampleAdminService.update(actorId, String.valueOf(found.getId()),
                        new ExamplePatchRequest(null, active, found.getVersion()));
            }
        }
    }

    private static IntentTargetType targetType(Map<String, Object> values) {
        return IntentTargetType.valueOf((String) values.get("targetType"));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> examplesOf(Map<String, Object> values) {
        return (List<Map<String, Object>>) values.get("examples");
    }
}
