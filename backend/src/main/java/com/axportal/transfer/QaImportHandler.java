package com.axportal.transfer;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.document.domain.Document;
import com.axportal.knowledge.QaAdminService;
import com.axportal.knowledge.QaItemRepository;
import com.axportal.knowledge.domain.QaItem;
import com.axportal.knowledge.dto.QaPatchRequest;
import com.axportal.knowledge.dto.QaWriteRequest;
import com.axportal.lookup.BusinessRepository;
import com.axportal.lookup.domain.Business;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * qa 가져오기. 내보내기(IMP05)의 레코드는 businessCode, key, question, answer, active다.
 *
 * 사업코드와 키로 기존 Q&A를 찾는다. 키는 서비스가 저장할 때처럼 대문자로 맞춰 비교한다.
 * 문서 해시와 쪽이 포함된 레코드는 대상 환경의 문서로 다시 연결한다.
 * 예전 파일이 두 필드를 생략하면 기존 연결을 유지한다. 파일에 없는 Q&A도 그대로 둔다.
 * 행 키는 사업마다 같은 키가 있을 수 있어 "사업코드/키"다.
 */
@Component
@RequiredArgsConstructor
public class QaImportHandler implements SettingsKindHandler {

    private static final Set<String> FIELDS =
            Set.of("businessCode", "key", "question", "answer", "active", "documentSha256", "page");
    private static final int MAX_KEY = 100;
    private static final int MAX_QUESTION = 1000;

    private final BusinessRepository businessRepository;
    private final QaItemRepository qaItemRepository;
    private final QaAdminService qaAdminService;
    private final TransferDocumentReference documentReferences;

    private record Source(boolean present, Document document, Integer page) {
        Long documentId() {
            return document == null ? null : document.getId();
        }
    }

    @Override
    public ImportKind kind() {
        return ImportKind.QA;
    }

    @Override
    public SettingsImportPlan plan(Long actorId, List<Map<String, Object>> records) {
        Map<String, Business> businesses = businessRepository.findAll().stream()
                .collect(Collectors.toMap(Business::getCode, b -> b, (a, b) -> a));
        int size = records.size();
        Business[] owners = new Business[size];
        String[] keys = new String[size];
        String[] questions = new String[size];
        String[] answers = new String[size];
        Boolean[] actives = new Boolean[size];
        List<List<ImportDtos.Issue>> issues = new ArrayList<>(size);
        Map<String, Integer> occurrences = new HashMap<>();

        for (int i = 0; i < size; i++) {
            Map<String, Object> record = records.get(i);
            List<ImportDtos.Issue> found = new ArrayList<>();
            for (String field : record.keySet()) {
                if (!FIELDS.contains(field)) {
                    found.add(new ImportDtos.Issue(field, "UNKNOWN_FIELD", "알 수 없는 필드입니다."));
                }
            }
            owners[i] = parseBusiness(record.get("businessCode"), businesses, found);
            keys[i] = parseText(record.get("key"), "key", MAX_KEY, found);
            if (keys[i] != null) {
                keys[i] = keys[i].toUpperCase(Locale.ROOT);
            }
            questions[i] = parseText(record.get("question"), "question", MAX_QUESTION, found);
            answers[i] = parseText(record.get("answer"), "answer", Integer.MAX_VALUE, found);
            Object active = record.get("active");
            if (active != null && !(active instanceof Boolean)) {
                found.add(new ImportDtos.Issue("active", "INVALID", "active는 true 또는 false여야 합니다."));
            } else {
                actives[i] = (Boolean) active;
            }
            issues.add(found);
            if (owners[i] != null && keys[i] != null) {
                occurrences.merge(owners[i].getCode() + "/" + keys[i], 1, Integer::sum);
            }
        }
        for (int i = 0; i < size; i++) {
            if (owners[i] != null && keys[i] != null
                    && occurrences.get(owners[i].getCode() + "/" + keys[i]) > 1) {
                issues.get(i).add(new ImportDtos.Issue("key", "DUPLICATE",
                        "파일에 같은 사업·키가 여러 번 있습니다."));
            }
        }

        Map<Long, Map<String, QaItem>> existing = new HashMap<>();
        Map<Long, Map<String, List<Document>>> documents = new HashMap<>();
        List<SettingsImportPlan.Row> rows = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            Map<String, QaItem> items = owners[i] == null ? Map.of()
                    : existing.computeIfAbsent(owners[i].getId(), this::itemsOf);
            List<ImportDtos.Issue> found = issues.get(i);
            Source source = found.isEmpty() ? source(owners[i].getId(), records.get(i), documents, found)
                    : new Source(false, null, null);
            rows.add(row(i + 2, owners[i], keys[i], questions[i], answers[i], actives[i],
                    source, found, items));
        }
        return SettingsImportPlan.of(rows);
    }

    @Override
    public Applied apply(Long actorId, SettingsImportPlan plan, Set<String> keepKeys) {
        int added = 0;
        int changed = 0;
        for (SettingsImportPlan.Row row : plan.rows()) {
            Map<String, Object> values = row.values();
            if (row.status() == ImportRowStatus.ADD) {
                documentReferences.lockReference(values);
                qaAdminService.create(actorId, new QaWriteRequest(
                        String.valueOf(values.get("businessId")), (String) values.get("key"),
                        (String) values.get("question"), (String) values.get("answer"),
                        documentId(values), (Integer) values.get("page"), (Boolean) values.get("active")));
                added++;
            } else if (row.status() == ImportRowStatus.CHANGE && !keepKeys.contains(row.key())) {
                documentReferences.lockReference(values);
                QaItem item = qaItemRepository.findById(row.existingId())
                        .orElseThrow(() -> new ApiException(ErrorCode.PREVIEW_STALE));
                QaPatchRequest patch = new QaPatchRequest();
                patch.setQuestion((String) values.get("question"));
                patch.setAnswer((String) values.get("answer"));
                if (values.get("active") != null) {
                    patch.setActive((Boolean) values.get("active"));
                }
                if (Boolean.TRUE.equals(values.get("sourcePresent"))) {
                    patch.setDocumentId(documentId(values));
                    patch.setPage((Integer) values.get("page"));
                }
                patch.setVersion(item.getVersion());
                qaAdminService.update(actorId, String.valueOf(item.getId()), patch);
                changed++;
            }
        }
        return new Applied(added, changed);
    }

    private SettingsImportPlan.Row row(int rowNumber, Business business, String key, String question,
                                       String answer, Boolean active, Source source,
                                       List<ImportDtos.Issue> issues, Map<String, QaItem> items) {
        String rowKey = business == null || key == null ? null : business.getCode() + "/" + key;
        if (!issues.isEmpty()) {
            return error(rowNumber, rowKey, issues);
        }
        QaItem item = items.get(key);
        Long existingDocumentId = item == null ? null : item.getDocumentId();
        if (source.document() != null && !source.document().isActive()
                && !Objects.equals(existingDocumentId, source.documentId())) {
            return error(rowNumber, rowKey, List.of(new ImportDtos.Issue("documentSha256",
                    "INACTIVE_DOCUMENT", "사용하지 않는 문서입니다.")));
        }
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("businessId", business.getId());
        values.put("key", key);
        values.put("question", question);
        values.put("answer", answer);
        values.put("active", active);
        values.put("sourcePresent", source.present());
        values.put("page", source.page());
        TransferDocumentReference.addResolvedValues(values, source.document());
        String sourceFingerprint = TransferDocumentReference.fingerprint(source.document());

        if (item == null) {
            if (!business.isActive()) {
                return error(rowNumber, rowKey, List.of(new ImportDtos.Issue("businessCode",
                        "INACTIVE", "사용하지 않는 사업에는 추가할 수 없습니다.")));
            }
            var changes = new ArrayList<>(List.of(new ImportDtos.Change("key", null, key),
                    new ImportDtos.Change("question", null, question),
                    new ImportDtos.Change("answer", null, answer),
                    new ImportDtos.Change("active", null, active == null || active)));
            addSourceChanges(changes, source, null, null);
            return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.ADD, rowKey, changes,
                    List.of(), List.of(), values, null, "add|" + business.getId() + sourceFingerprint);
        }

        List<ImportDtos.Change> changes = new ArrayList<>();
        if (!question.equals(item.getQuestion())) {
            changes.add(new ImportDtos.Change("question", item.getQuestion(), question));
        }
        if (!answer.equals(item.getAnswer())) {
            changes.add(new ImportDtos.Change("answer", item.getAnswer(), answer));
        }
        if (active != null && active != item.isActive()) {
            changes.add(new ImportDtos.Change("active", item.isActive(), active));
        }
        addSourceChanges(changes, source, existingDocumentId, item.getPageNo());
        String fingerprint = item.getId() + "|" + item.getVersion() + sourceFingerprint;
        if (changes.isEmpty()) {
            return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.UNCHANGED, rowKey,
                    List.of(), List.of(), List.of(), values, item.getId(), "same|" + fingerprint);
        }
        return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.CHANGE, rowKey, changes,
                List.of(), List.of(), values, item.getId(), "change|" + fingerprint);
    }

    private Source source(Long businessId, Map<String, Object> record,
                          Map<Long, Map<String, List<Document>>> documents, List<ImportDtos.Issue> issues) {
        boolean present = record.containsKey("documentSha256");
        if (!present && record.containsKey("page")) {
            issues.add(new ImportDtos.Issue("documentSha256", "DOCUMENT_REQUIRED", "쪽을 가져오려면 문서 해시 필드가 필요합니다."));
            return new Source(false, null, null);
        }
        Object hash = record.get("documentSha256");
        Document document = hash == null ? null : documentReferences.resolve(
                documents.computeIfAbsent(businessId, documentReferences::byHash),
                hash, "documentSha256", issues);
        Object rawPage = record.get("page");
        Integer page = rawPage instanceof Integer value ? value : null;
        if (rawPage != null && (page == null || page < 1)) {
            issues.add(new ImportDtos.Issue("page", "INVALID_PAGE", "쪽은 1 이상의 정수여야 합니다."));
        } else if (page != null) {
            if (hash == null) {
                issues.add(new ImportDtos.Issue("page", "DOCUMENT_REQUIRED", "쪽을 가져오려면 PDF가 필요합니다."));
            } else if (document != null && (document.getPageCount() == null || page > document.getPageCount())) {
                issues.add(new ImportDtos.Issue("page", "PAGE_OUT_OF_RANGE", "대상 PDF의 색인과 쪽 범위를 확인해 주세요."));
            }
        }
        return new Source(present, document, page);
    }

    private static void addSourceChanges(List<ImportDtos.Change> changes, Source source,
                                         Long beforeDocumentId, Integer beforePage) {
        if (!source.present()) {
            return;
        }
        if (!Objects.equals(beforeDocumentId, source.documentId())) {
            changes.add(new ImportDtos.Change("documentId", Objects.toString(beforeDocumentId, null),
                    Objects.toString(source.documentId(), null)));
        }
        if (!Objects.equals(beforePage, source.page())) {
            changes.add(new ImportDtos.Change("page", beforePage, source.page()));
        }
    }

    private static String documentId(Map<String, Object> values) {
        return Objects.toString(values.get("resolvedDocumentId"), null);
    }

    private static SettingsImportPlan.Row error(int rowNumber, String key,
                                                List<ImportDtos.Issue> issues) {
        String codes = issues.stream().map(ImportDtos.Issue::code).collect(Collectors.joining(","));
        return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.ERROR, key,
                List.of(), issues, List.of(), Map.of(), null, "error|" + codes);
    }

    private Map<String, QaItem> itemsOf(Long businessId) {
        return qaItemRepository.findByBusinessIdOrderByIdAsc(businessId).stream()
                .collect(Collectors.toMap(QaItem::getQaKey, item -> item, (a, b) -> a));
    }

    private static Business parseBusiness(Object raw, Map<String, Business> businesses,
                                          List<ImportDtos.Issue> issues) {
        if (!(raw instanceof String code) || code.isBlank()) {
            issues.add(new ImportDtos.Issue("businessCode", "REQUIRED", "businessCode가 필요합니다."));
            return null;
        }
        Business business = businesses.get(code.trim());
        if (business == null) {
            issues.add(new ImportDtos.Issue("businessCode", "NOT_FOUND", "사업을 찾을 수 없습니다."));
        }
        return business;
    }

    private static String parseText(Object raw, String field, int max, List<ImportDtos.Issue> issues) {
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
}
