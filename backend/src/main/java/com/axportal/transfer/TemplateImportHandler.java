package com.axportal.transfer;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.lookup.AreaRepository;
import com.axportal.lookup.BusinessRepository;
import com.axportal.lookup.domain.Area;
import com.axportal.lookup.domain.Business;
import com.axportal.template.TaskTemplateRepository;
import com.axportal.template.TemplateAdminService;
import com.axportal.template.domain.TaskTemplate;
import com.axportal.template.domain.TemplateBase;
import com.axportal.template.dto.TemplatePatchRequest;
import com.axportal.template.dto.TemplateWriteRequest;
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
 * templates 가져오기. 내보내기(IMP05)의 레코드는 businessCode, key, name, stage, areaCode,
 * tags, base, offset, offsetLong, offsetShort, performer, system, needsReview, active다.
 *
 * 사업코드와 키로 기존 템플릿을 찾는다. 키는 서비스가 저장할 때처럼 대문자로 맞춰 비교한다.
 * 영역은 areaCode로 같은 사업 안에서 찾는다. 문서 연결(documentId)은 내보내기에 없으므로
 * 건드리지 않는다. 파일에 없는 템플릿도 그대로 둔다.
 *
 * 선택 필드(tags, offsetLong, offsetShort, performer, system)는 파일에 키가 없으면 수정에서
 * 건드리지 않고, 키가 있으면 null도 값으로 본다. 템플릿을 바꿔도 이미 만든 할 일은
 * 바뀌지 않는다(명세 TPL04).
 * 서비스를 직접 호출하면 DTO 검증이 걸리지 않으므로 길이와 범위를 여기서 검사한다.
 */
@Component
@RequiredArgsConstructor
public class TemplateImportHandler implements SettingsKindHandler {

    private static final Set<String> FIELDS = Set.of("businessCode", "key", "name", "stage",
            "areaCode", "tags", "base", "offset", "offsetLong", "offsetShort", "performer",
            "system", "needsReview", "active");
    private static final int MAX_KEY = 100;
    private static final int MAX_NAME = 200;
    private static final int MAX_STAGE = 100;
    private static final int MAX_TAG = 100;
    private static final int MAX_TEXT = 200;
    private static final int MAX_OFFSET = 3660;

    private final BusinessRepository businessRepository;
    private final AreaRepository areaRepository;
    private final TaskTemplateRepository templateRepository;
    private final TemplateAdminService templateAdminService;

    /** 레코드 한 줄을 읽은 결과. 필드가 파일에 있었는지를 Present로 따로 둔다. */
    private static final class In {
        final List<ImportDtos.Issue> issues = new ArrayList<>();
        Business business;
        String key;
        String name;
        String stage;
        String areaCode;
        TemplateBase base;
        Integer offset;
        boolean tagsPresent;
        List<String> tags;
        boolean offsetLongPresent;
        Integer offsetLong;
        boolean offsetShortPresent;
        Integer offsetShort;
        boolean performerPresent;
        String performer;
        boolean systemPresent;
        String system;
        Boolean needsReview;
        Boolean active;
    }

    @Override
    public ImportKind kind() {
        return ImportKind.TEMPLATES;
    }

    @Override
    public SettingsImportPlan plan(Long actorId, List<Map<String, Object>> records) {
        Map<String, Business> businesses = businessRepository.findAll().stream()
                .collect(Collectors.toMap(Business::getCode, b -> b, (a, b) -> a));
        int size = records.size();
        List<In> inputs = new ArrayList<>(size);
        Map<String, Integer> occurrences = new HashMap<>();
        for (int i = 0; i < size; i++) {
            In in = parse(records.get(i), businesses);
            inputs.add(in);
            if (in.business != null && in.key != null) {
                occurrences.merge(in.business.getCode() + "/" + in.key, 1, Integer::sum);
            }
        }
        for (In in : inputs) {
            if (in.business != null && in.key != null
                    && occurrences.get(in.business.getCode() + "/" + in.key) > 1) {
                in.issues.add(new ImportDtos.Issue("key", "DUPLICATE",
                        "파일에 같은 사업·키가 여러 번 있습니다."));
            }
        }

        Map<Long, Map<String, TaskTemplate>> templatesByBusiness = new HashMap<>();
        Map<Long, List<Area>> areasByBusiness = new HashMap<>();
        List<SettingsImportPlan.Row> rows = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            In in = inputs.get(i);
            Map<String, TaskTemplate> templates = Map.of();
            List<Area> areas = List.of();
            if (in.business != null) {
                Long businessId = in.business.getId();
                templates = templatesByBusiness.computeIfAbsent(businessId, this::templatesOf);
                areas = areasByBusiness.computeIfAbsent(businessId,
                        id -> areaRepository.findByBusinessIdOrderByDisplayOrderAscIdAsc(id));
            }
            rows.add(row(i + 2, in, templates, areas));
        }
        return SettingsImportPlan.of(rows);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Applied apply(Long actorId, SettingsImportPlan plan, Set<String> keepKeys) {
        int added = 0;
        int changed = 0;
        for (SettingsImportPlan.Row row : plan.rows()) {
            Map<String, Object> v = row.values();
            if (row.status() == ImportRowStatus.ADD) {
                templateAdminService.create(actorId, new TemplateWriteRequest(
                        String.valueOf(v.get("businessId")), (String) v.get("key"),
                        (String) v.get("name"), (String) v.get("stage"),
                        String.valueOf(v.get("areaId")), (List<String>) v.get("tags"),
                        (TemplateBase) v.get("base"), (Integer) v.get("offset"),
                        (Integer) v.get("offsetLong"), (Integer) v.get("offsetShort"),
                        (String) v.get("performer"), (String) v.get("system"), null,
                        (Boolean) v.get("needsReview"), (Boolean) v.get("active")));
                added++;
            } else if (row.status() == ImportRowStatus.CHANGE && !keepKeys.contains(row.key())) {
                TaskTemplate template = templateRepository.findById(row.existingId())
                        .orElseThrow(() -> new ApiException(ErrorCode.PREVIEW_STALE));
                TemplatePatchRequest patch = new TemplatePatchRequest();
                patch.setName((String) v.get("name"));
                patch.setStage((String) v.get("stage"));
                patch.setAreaId(String.valueOf(v.get("areaId")));
                patch.setBase((TemplateBase) v.get("base"));
                patch.setOffset((Integer) v.get("offset"));
                if (v.containsKey("tags")) {
                    patch.setTags((List<String>) v.get("tags"));
                }
                if (v.containsKey("offsetLong")) {
                    patch.setOffsetLong((Integer) v.get("offsetLong"));
                }
                if (v.containsKey("offsetShort")) {
                    patch.setOffsetShort((Integer) v.get("offsetShort"));
                }
                if (v.containsKey("performer")) {
                    patch.setPerformer((String) v.get("performer"));
                }
                if (v.containsKey("system")) {
                    patch.setSystem((String) v.get("system"));
                }
                if (v.get("needsReview") != null) {
                    patch.setNeedsReview((Boolean) v.get("needsReview"));
                }
                if (v.get("active") != null) {
                    patch.setActive((Boolean) v.get("active"));
                }
                patch.setVersion(template.getVersion());
                templateAdminService.patch(actorId, String.valueOf(template.getId()), patch);
                changed++;
            }
        }
        return new Applied(added, changed);
    }

    private In parse(Map<String, Object> record, Map<String, Business> businesses) {
        In in = new In();
        for (String field : record.keySet()) {
            if (!FIELDS.contains(field)) {
                in.issues.add(new ImportDtos.Issue(field, "UNKNOWN_FIELD", "알 수 없는 필드입니다."));
            }
        }
        in.business = parseBusiness(record.get("businessCode"), businesses, in.issues);
        String key = requiredText(record.get("key"), "key", MAX_KEY, in.issues);
        in.key = key == null ? null : key.toUpperCase(Locale.ROOT);
        in.name = requiredText(record.get("name"), "name", MAX_NAME, in.issues);
        in.stage = requiredText(record.get("stage"), "stage", MAX_STAGE, in.issues);
        in.areaCode = requiredText(record.get("areaCode"), "areaCode", Integer.MAX_VALUE, in.issues);
        in.base = parseBase(record.get("base"), in.issues);
        in.offset = parseOffset(record.get("offset"), "offset", true, in.issues);

        if (record.containsKey("tags")) {
            in.tagsPresent = true;
            in.tags = parseTags(record.get("tags"), in.issues);
        }
        if (record.containsKey("offsetLong")) {
            in.offsetLongPresent = true;
            in.offsetLong = parseOffset(record.get("offsetLong"), "offsetLong", false, in.issues);
        }
        if (record.containsKey("offsetShort")) {
            in.offsetShortPresent = true;
            in.offsetShort = parseOffset(record.get("offsetShort"), "offsetShort", false, in.issues);
        }
        if (record.containsKey("performer")) {
            in.performerPresent = true;
            in.performer = optionalText(record.get("performer"), "performer", in.issues);
        }
        if (record.containsKey("system")) {
            in.systemPresent = true;
            in.system = optionalText(record.get("system"), "system", in.issues);
        }
        in.needsReview = parseBoolean(record.get("needsReview"), "needsReview", in.issues);
        in.active = parseBoolean(record.get("active"), "active", in.issues);
        return in;
    }

    private SettingsImportPlan.Row row(int rowNumber, In in, Map<String, TaskTemplate> templates,
                                       List<Area> areas) {
        String rowKey = in.business == null || in.key == null
                ? null : in.business.getCode() + "/" + in.key;
        if (!in.issues.isEmpty()) {
            return error(rowNumber, rowKey, in.issues);
        }
        Area area = areas.stream().filter(a -> a.getCode().equals(in.areaCode)).findFirst()
                .orElse(null);
        if (area == null) {
            return error(rowNumber, rowKey, List.of(new ImportDtos.Issue("areaCode", "NOT_FOUND",
                    "이 사업에서 영역을 찾을 수 없습니다.")));
        }
        TaskTemplate template = templates.get(in.key);

        Map<String, Object> values = new LinkedHashMap<>();
        values.put("businessId", in.business.getId());
        values.put("key", in.key);
        values.put("name", in.name);
        values.put("stage", in.stage);
        values.put("areaId", area.getId());
        values.put("base", in.base);
        values.put("offset", in.offset);
        if (in.tagsPresent) {
            values.put("tags", in.tags);
        }
        if (in.offsetLongPresent) {
            values.put("offsetLong", in.offsetLong);
        }
        if (in.offsetShortPresent) {
            values.put("offsetShort", in.offsetShort);
        }
        if (in.performerPresent) {
            values.put("performer", in.performer);
        }
        if (in.systemPresent) {
            values.put("system", in.system);
        }
        values.put("needsReview", in.needsReview);
        values.put("active", in.active);

        if (template == null) {
            if (!in.business.isActive()) {
                return error(rowNumber, rowKey, List.of(new ImportDtos.Issue("businessCode",
                        "INACTIVE", "사용하지 않는 사업에는 추가할 수 없습니다.")));
            }
            if (!area.isActive()) {
                return error(rowNumber, rowKey, List.of(new ImportDtos.Issue("areaCode",
                        "INACTIVE", "사용하지 않는 영역입니다.")));
            }
            List<ImportDtos.Change> adds = new ArrayList<>();
            adds.add(new ImportDtos.Change("key", null, in.key));
            adds.add(new ImportDtos.Change("name", null, in.name));
            adds.add(new ImportDtos.Change("stage", null, in.stage));
            adds.add(new ImportDtos.Change("areaCode", null, in.areaCode));
            adds.add(new ImportDtos.Change("base", null, in.base.name()));
            adds.add(new ImportDtos.Change("offset", null, in.offset));
            if (in.tags != null && !in.tags.isEmpty()) {
                adds.add(new ImportDtos.Change("tags", null, in.tags));
            }
            if (in.offsetLong != null) {
                adds.add(new ImportDtos.Change("offsetLong", null, in.offsetLong));
            }
            if (in.offsetShort != null) {
                adds.add(new ImportDtos.Change("offsetShort", null, in.offsetShort));
            }
            if (in.performer != null) {
                adds.add(new ImportDtos.Change("performer", null, in.performer));
            }
            if (in.system != null) {
                adds.add(new ImportDtos.Change("system", null, in.system));
            }
            adds.add(new ImportDtos.Change("needsReview", null, Boolean.TRUE.equals(in.needsReview)));
            adds.add(new ImportDtos.Change("active", null, in.active == null || in.active));
            return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.ADD, rowKey, adds,
                    List.of(), List.of(), values, null, "add|" + in.business.getId());
        }

        // 서비스 수정과 같다. 영역이 그대로면 비활성이어도 막지 않는다
        boolean areaChanged = !area.getId().equals(template.getAreaId());
        if (areaChanged && !area.isActive()) {
            return error(rowNumber, rowKey, List.of(new ImportDtos.Issue("areaCode",
                    "INACTIVE", "사용하지 않는 영역입니다.")));
        }

        List<ImportDtos.Change> changes = new ArrayList<>();
        if (!in.name.equals(template.getName())) {
            changes.add(new ImportDtos.Change("name", template.getName(), in.name));
        }
        if (!in.stage.equals(template.getStage())) {
            changes.add(new ImportDtos.Change("stage", template.getStage(), in.stage));
        }
        if (areaChanged) {
            String before = areas.stream().filter(a -> a.getId().equals(template.getAreaId()))
                    .map(Area::getCode).findFirst().orElse(String.valueOf(template.getAreaId()));
            changes.add(new ImportDtos.Change("areaCode", before, in.areaCode));
        }
        if (in.base != template.getBaseType()) {
            changes.add(new ImportDtos.Change("base", template.getBaseType().name(), in.base.name()));
        }
        if (in.offset != template.getOffsetDays()) {
            changes.add(new ImportDtos.Change("offset", template.getOffsetDays(), in.offset));
        }
        if (in.tagsPresent && !in.tags.equals(template.getTags())) {
            changes.add(new ImportDtos.Change("tags", template.getTags(), in.tags));
        }
        if (in.offsetLongPresent && !Objects.equals(in.offsetLong, template.getOffsetDaysLong())) {
            changes.add(new ImportDtos.Change("offsetLong", template.getOffsetDaysLong(), in.offsetLong));
        }
        if (in.offsetShortPresent && !Objects.equals(in.offsetShort, template.getOffsetDaysShort())) {
            changes.add(new ImportDtos.Change("offsetShort", template.getOffsetDaysShort(), in.offsetShort));
        }
        if (in.performerPresent && !Objects.equals(in.performer, template.getPerformer())) {
            changes.add(new ImportDtos.Change("performer", template.getPerformer(), in.performer));
        }
        if (in.systemPresent && !Objects.equals(in.system, template.getSystemName())) {
            changes.add(new ImportDtos.Change("system", template.getSystemName(), in.system));
        }
        if (in.needsReview != null && in.needsReview != template.isNeedsReview()) {
            changes.add(new ImportDtos.Change("needsReview", template.isNeedsReview(), in.needsReview));
        }
        if (in.active != null && in.active != template.isActive()) {
            changes.add(new ImportDtos.Change("active", template.isActive(), in.active));
        }
        String fingerprint = template.getId() + "|" + template.getVersion();
        if (changes.isEmpty()) {
            return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.UNCHANGED, rowKey,
                    List.of(), List.of(), List.of(), values, template.getId(), "same|" + fingerprint);
        }
        return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.CHANGE, rowKey, changes,
                List.of(), List.of(), values, template.getId(), "change|" + fingerprint);
    }

    private static SettingsImportPlan.Row error(int rowNumber, String key,
                                                List<ImportDtos.Issue> issues) {
        String codes = issues.stream().map(ImportDtos.Issue::code).collect(Collectors.joining(","));
        return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.ERROR, key,
                List.of(), issues, List.of(), Map.of(), null, "error|" + codes);
    }

    private Map<String, TaskTemplate> templatesOf(Long businessId) {
        return templateRepository.findByBusinessIdOrderByStageAscIdAsc(businessId).stream()
                .collect(Collectors.toMap(TaskTemplate::getTemplateKey, t -> t, (a, b) -> a));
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

    private static String requiredText(Object raw, String field, int max,
                                       List<ImportDtos.Issue> issues) {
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

    /** null은 해제 값이다. 문자열이면 길이만 본다. */
    private static String optionalText(Object raw, String field, List<ImportDtos.Issue> issues) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof String text)) {
            issues.add(new ImportDtos.Issue(field, "INVALID", field + "은(는) 문자열이어야 합니다."));
            return null;
        }
        if (text.length() > MAX_TEXT) {
            issues.add(new ImportDtos.Issue(field, "TOO_LONG", MAX_TEXT + "자 이하여야 합니다."));
            return null;
        }
        return text;
    }

    private static TemplateBase parseBase(Object raw, List<ImportDtos.Issue> issues) {
        if (!(raw instanceof String text) || text.isBlank()) {
            issues.add(new ImportDtos.Issue("base", "REQUIRED", "base가 필요합니다."));
            return null;
        }
        try {
            return TemplateBase.valueOf(text.trim());
        } catch (IllegalArgumentException e) {
            issues.add(new ImportDtos.Issue("base", "INVALID",
                    "base는 START, END, CYCLE_END, ALWAYS 중 하나여야 합니다."));
            return null;
        }
    }

    private static Integer parseOffset(Object raw, String field, boolean required,
                                       List<ImportDtos.Issue> issues) {
        if (raw == null) {
            if (required) {
                issues.add(new ImportDtos.Issue(field, "REQUIRED", field + "이(가) 필요합니다."));
            }
            return null;
        }
        long value;
        if (raw instanceof Integer i) {
            value = i;
        } else if (raw instanceof Long l) {
            value = l;
        } else {
            issues.add(new ImportDtos.Issue(field, "INVALID", field + "은(는) 정수여야 합니다."));
            return null;
        }
        if (value < -MAX_OFFSET || value > MAX_OFFSET) {
            issues.add(new ImportDtos.Issue(field, "OUT_OF_RANGE",
                    "-" + MAX_OFFSET + " 이상 " + MAX_OFFSET + " 이하여야 합니다."));
            return null;
        }
        return (int) value;
    }

    private static List<String> parseTags(Object raw, List<ImportDtos.Issue> issues) {
        if (raw == null) {
            return List.of();
        }
        if (!(raw instanceof List<?> list)) {
            issues.add(new ImportDtos.Issue("tags", "INVALID", "tags는 문자열 배열이어야 합니다."));
            return null;
        }
        List<String> tags = new ArrayList<>(list.size());
        for (Object item : list) {
            if (!(item instanceof String text) || text.isBlank()) {
                issues.add(new ImportDtos.Issue("tags", "INVALID", "태그는 비어 있지 않은 문자열이어야 합니다."));
                return null;
            }
            String tag = text.trim();
            if (tag.length() > MAX_TAG) {
                issues.add(new ImportDtos.Issue("tags", "TOO_LONG", "태그는 " + MAX_TAG + "자 이하여야 합니다."));
                return null;
            }
            tags.add(tag);
        }
        return tags;
    }

    private static Boolean parseBoolean(Object raw, String field, List<ImportDtos.Issue> issues) {
        if (raw != null && !(raw instanceof Boolean)) {
            issues.add(new ImportDtos.Issue(field, "INVALID", field + "은(는) true 또는 false여야 합니다."));
            return null;
        }
        return (Boolean) raw;
    }
}
