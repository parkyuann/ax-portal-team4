package com.axportal.transfer;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.lookup.AreaRepository;
import com.axportal.lookup.BusinessRepository;
import com.axportal.lookup.LookupAdminService;
import com.axportal.lookup.OrgUnitRepository;
import com.axportal.lookup.domain.Area;
import com.axportal.lookup.domain.Business;
import com.axportal.lookup.domain.OrgUnit;
import com.axportal.lookup.dto.BusinessPatchRequest;
import com.axportal.lookup.dto.BusinessWriteRequest;
import com.axportal.lookup.dto.LookupPatchRequest;
import com.axportal.lookup.dto.LookupWriteRequest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * lists 가져오기. 내보내기(IMP05)의 레코드는 list(businesses, areas, org-units)로 갈리고
 * 공통으로 code, name, displayOrder, active가 있다. 영역과 조직 단위에는 businessCode가
 * 더 있고, 영역은 allowCrossAreaRead, 조직 단위는 isPublic을 가진다.
 *
 * 행 키는 businesses/코드, areas/사업코드/코드, org-units/사업코드/코드다. 코드는 서비스가
 * 대소문자를 바꾸지 않으므로 그대로 비교한다. 파일에 없는 항목은 그대로 둔다(삭제 없음).
 *
 * 같은 파일에서 새로 만드는 사업 아래의 영역·조직 단위도 허용한다. 적용은 사업, 영역,
 * 조직 단위 순으로 처리해 사업이 먼저 있게 한다. 사업을 비활성으로 두는 파일이면 그 아래
 * 새 항목은 서비스 규칙대로 추가할 수 없다.
 * 서비스를 직접 호출하면 DTO 검증이 걸리지 않으므로 길이를 여기서 검사한다.
 */
@Component
@RequiredArgsConstructor
public class ListsImportHandler implements SettingsKindHandler {

    private static final String BUSINESSES = "businesses";
    private static final String AREAS = "areas";
    private static final String ORG_UNITS = "org-units";
    private static final Set<String> LISTS = Set.of(BUSINESSES, AREAS, ORG_UNITS);
    private static final Set<String> BUSINESS_FIELDS =
            Set.of("list", "code", "name", "displayOrder", "active");
    private static final Set<String> AREA_FIELDS = Set.of("list", "businessCode", "code", "name",
            "displayOrder", "active", "allowCrossAreaRead");
    private static final Set<String> ORG_UNIT_FIELDS = Set.of("list", "businessCode", "code",
            "name", "displayOrder", "active", "isPublic");
    private static final int MAX_CODE = 100;
    private static final int MAX_NAME = 200;

    private final BusinessRepository businessRepository;
    private final AreaRepository areaRepository;
    private final OrgUnitRepository orgUnitRepository;
    private final LookupAdminService lookupAdminService;

    private static final class In {
        final List<ImportDtos.Issue> issues = new ArrayList<>();
        String list;
        String businessCode;
        String code;
        String name;
        Integer order;
        Boolean active;
        Boolean flag;
    }

    /** 사업의 기존 ID(새 사업이면 null)와 파일을 반영한 최종 활성 여부. */
    private record BizInfo(Long id, boolean active) {
    }

    /** 영역·조직 단위를 같은 모양으로 다루려고 필요한 값만 뽑은 것. flag는 allowCrossAreaRead 또는 isPublic. */
    private record Child(Long id, int version, String name, int order, boolean active,
                         boolean flag) {
    }

    @Override
    public ImportKind kind() {
        return ImportKind.LISTS;
    }

    @Override
    public SettingsImportPlan plan(Long actorId, List<Map<String, Object>> records) {
        int size = records.size();
        List<In> inputs = new ArrayList<>(size);
        Map<String, Integer> occurrences = new HashMap<>();
        for (Map<String, Object> record : records) {
            In in = parse(record);
            inputs.add(in);
            String rawKey = rawKeyOf(in);
            if (rawKey != null && rawKey.length() > MAX_KEY) {
                in.issues.add(new ImportDtos.Issue("code", "TOO_LONG",
                        "행 키가 " + MAX_KEY + "자를 넘습니다. 사업 코드와 코드를 줄여 주세요."));
            }
            String key = keyOf(in);
            if (key != null) {
                occurrences.merge(key, 1, Integer::sum);
            }
        }
        for (In in : inputs) {
            String key = keyOf(in);
            if (key != null && occurrences.get(key) > 1) {
                in.issues.add(new ImportDtos.Issue("code", "DUPLICATE",
                        "파일에 같은 항목이 여러 번 있습니다."));
            }
        }

        Map<String, Business> existingBusinesses = businessRepository.findAll().stream()
                .collect(Collectors.toMap(Business::getCode, b -> b, (a, b) -> a));
        Map<String, BizInfo> infos = new HashMap<>();
        existingBusinesses.forEach((code, b) -> infos.put(code, new BizInfo(b.getId(), b.isActive())));
        for (In in : inputs) {
            if (BUSINESSES.equals(in.list) && in.issues.isEmpty()) {
                Business existing = existingBusinesses.get(in.code);
                boolean active = in.active != null ? in.active
                        : existing == null || existing.isActive();
                infos.put(in.code, new BizInfo(existing == null ? null : existing.getId(), active));
            }
        }

        Map<String, Map<String, Child>> childCache = new HashMap<>();
        List<SettingsImportPlan.Row> rows = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            In in = inputs.get(i);
            int rowNumber = i + 2;
            String key = keyOf(in);
            if (!in.issues.isEmpty()) {
                rows.add(error(rowNumber, key, in.issues));
            } else if (BUSINESSES.equals(in.list)) {
                rows.add(businessRow(rowNumber, key, in, existingBusinesses.get(in.code)));
            } else {
                BizInfo info = infos.get(in.businessCode);
                if (info == null) {
                    rows.add(error(rowNumber, key, List.of(new ImportDtos.Issue("businessCode",
                            "NOT_FOUND", "사업을 찾을 수 없습니다."))));
                    continue;
                }
                Map<String, Child> children = info.id() == null ? Map.of()
                        : childCache.computeIfAbsent(in.list + "/" + info.id(),
                                k -> childrenOf(in.list, info.id()));
                rows.add(childRow(rowNumber, key, in, info, children.get(in.code)));
            }
        }
        return SettingsImportPlan.of(rows);
    }

    @Override
    public Applied apply(Long actorId, SettingsImportPlan plan, Set<String> keepKeys) {
        checkKeptBusinesses(plan, keepKeys);
        int added = 0;
        int changed = 0;
        for (String list : List.of(BUSINESSES, AREAS, ORG_UNITS)) {
            // 사업을 만든 뒤에 영역·조직 단위가 사업 ID를 찾을 수 있게 목록마다 새로 읽는다
            Map<String, Long> businessIds = BUSINESSES.equals(list) ? Map.of()
                    : businessRepository.findAll().stream()
                            .collect(Collectors.toMap(Business::getCode, Business::getId, (a, b) -> a));
            for (SettingsImportPlan.Row row : plan.rows()) {
                Map<String, Object> v = row.values();
                if (!list.equals(v.get("list"))) {
                    continue;
                }
                if (row.status() == ImportRowStatus.ADD) {
                    add(actorId, list, v, businessIds);
                    added++;
                } else if (row.status() == ImportRowStatus.CHANGE && !keepKeys.contains(row.key())) {
                    change(actorId, list, row, v);
                    changed++;
                }
            }
        }
        return new Applied(added, changed);
    }

    /**
     * 활성으로 바꾸는 사업을 "유지"로 고르면 사업은 비활성인 채로 남는다. 그 아래 새 영역·조직 단위를
     * 추가하면 서비스가 거절해 적용 전체가 되돌아가므로, 아무것도 쓰기 전에 이유를 알린다.
     */
    private static void checkKeptBusinesses(SettingsImportPlan plan, Set<String> keepKeys) {
        List<ApiException.FieldError> errors = new ArrayList<>();
        for (SettingsImportPlan.Row business : plan.rows()) {
            if (business.status() != ImportRowStatus.CHANGE || !keepKeys.contains(business.key())
                    || !BUSINESSES.equals(business.values().get("list"))
                    || !activates(business)) {
                continue;
            }
            Object code = business.values().get("code");
            boolean hasNewChild = plan.rows().stream().anyMatch(row ->
                    row.status() == ImportRowStatus.ADD
                            && !BUSINESSES.equals(row.values().get("list"))
                            && code.equals(row.values().get("businessCode")));
            if (hasNewChild) {
                errors.add(new ApiException.FieldError("keepKeys", "KEEP_CONFLICT",
                        "활성으로 바꾸는 사업을 유지하면 그 아래 새 항목을 추가할 수 없습니다: "
                                + business.key()));
            }
        }
        if (!errors.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, errors);
        }
    }

    private static boolean activates(SettingsImportPlan.Row row) {
        return row.changes().stream().anyMatch(change ->
                "active".equals(change.field()) && Boolean.TRUE.equals(change.after()));
    }

    private void add(Long actorId, String list, Map<String, Object> v, Map<String, Long> businessIds) {
        if (BUSINESSES.equals(list)) {
            lookupAdminService.createBusiness(actorId, new BusinessWriteRequest(
                    (String) v.get("code"), (String) v.get("name"),
                    (Boolean) v.get("active"), (Integer) v.get("displayOrder")));
            return;
        }
        Long businessId = businessIds.get((String) v.get("businessCode"));
        if (businessId == null) {
            throw new ApiException(ErrorCode.PREVIEW_STALE);
        }
        boolean area = AREAS.equals(list);
        lookupAdminService.createLookup(actorId, list, new LookupWriteRequest(
                String.valueOf(businessId), (String) v.get("code"), (String) v.get("name"),
                (Boolean) v.get("active"), (Integer) v.get("displayOrder"),
                area ? null : (Boolean) v.get("isPublic"),
                area ? (Boolean) v.get("allowCrossAreaRead") : null));
    }

    private void change(Long actorId, String list, SettingsImportPlan.Row row, Map<String, Object> v) {
        String id = String.valueOf(row.existingId());
        if (BUSINESSES.equals(list)) {
            Business business = businessRepository.findById(row.existingId())
                    .orElseThrow(() -> new ApiException(ErrorCode.PREVIEW_STALE));
            lookupAdminService.patchBusiness(actorId, id, new BusinessPatchRequest(
                    (String) v.get("name"), (Boolean) v.get("active"),
                    (Integer) v.get("displayOrder"), business.getVersion()));
            return;
        }
        boolean area = AREAS.equals(list);
        int version = area
                ? areaRepository.findById(row.existingId())
                        .orElseThrow(() -> new ApiException(ErrorCode.PREVIEW_STALE)).getVersion()
                : orgUnitRepository.findById(row.existingId())
                        .orElseThrow(() -> new ApiException(ErrorCode.PREVIEW_STALE)).getVersion();
        lookupAdminService.patchLookup(actorId, list, id, new LookupPatchRequest(
                (String) v.get("name"), (Boolean) v.get("active"), (Integer) v.get("displayOrder"),
                area ? null : (Boolean) v.get("isPublic"),
                area ? (Boolean) v.get("allowCrossAreaRead") : null, version));
    }

    private In parse(Map<String, Object> record) {
        In in = new In();
        Object rawList = record.get("list");
        if (!(rawList instanceof String text) || text.isBlank()) {
            in.issues.add(new ImportDtos.Issue("list", "REQUIRED", "list가 필요합니다."));
        } else if (!LISTS.contains(text.trim())) {
            in.issues.add(new ImportDtos.Issue("list", "INVALID",
                    "list는 businesses, areas, org-units 중 하나여야 합니다."));
        } else {
            in.list = text.trim();
        }
        if (in.list == null) {
            return in;
        }
        Set<String> allowed = switch (in.list) {
            case BUSINESSES -> BUSINESS_FIELDS;
            case AREAS -> AREA_FIELDS;
            default -> ORG_UNIT_FIELDS;
        };
        for (String field : record.keySet()) {
            if (!allowed.contains(field)) {
                in.issues.add(new ImportDtos.Issue(field, "UNKNOWN_FIELD", "알 수 없는 필드입니다."));
            }
        }
        if (!BUSINESSES.equals(in.list)) {
            in.businessCode = requiredText(record.get("businessCode"), "businessCode", MAX_CODE, in.issues);
        }
        in.code = requiredText(record.get("code"), "code", MAX_CODE, in.issues);
        in.name = requiredText(record.get("name"), "name", MAX_NAME, in.issues);
        in.order = parseOrder(record.get("displayOrder"), in.issues);
        in.active = parseBoolean(record.get("active"), "active", in.issues);
        if (AREAS.equals(in.list)) {
            in.flag = parseBoolean(record.get("allowCrossAreaRead"), "allowCrossAreaRead", in.issues);
        } else if (ORG_UNITS.equals(in.list)) {
            in.flag = parseBoolean(record.get("isPublic"), "isPublic", in.issues);
        }
        return in;
    }

    /** import_rows.row_key는 varchar(200)이라 이보다 긴 키는 행에 저장할 수 없다. */
    private static final int MAX_KEY = 200;

    private static String rawKeyOf(In in) {
        if (in.list == null || in.code == null) {
            return null;
        }
        if (BUSINESSES.equals(in.list)) {
            return BUSINESSES + "/" + in.code;
        }
        return in.businessCode == null ? null : in.list + "/" + in.businessCode + "/" + in.code;
    }

    /** 200자를 넘는 키는 저장할 수 없어 null로 둔다. 길이 오류는 plan이 따로 알린다. */
    private static String keyOf(In in) {
        String key = rawKeyOf(in);
        return key != null && key.length() > MAX_KEY ? null : key;
    }

    private SettingsImportPlan.Row businessRow(int rowNumber, String key, In in, Business existing) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("list", BUSINESSES);
        values.put("code", in.code);
        values.put("name", in.name);
        values.put("displayOrder", in.order);
        values.put("active", in.active);

        if (existing == null) {
            List<ImportDtos.Change> adds = new ArrayList<>();
            adds.add(new ImportDtos.Change("code", null, in.code));
            adds.add(new ImportDtos.Change("name", null, in.name));
            if (in.order != null) {
                adds.add(new ImportDtos.Change("displayOrder", null, in.order));
            }
            adds.add(new ImportDtos.Change("active", null, in.active == null || in.active));
            return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.ADD, key, adds,
                    List.of(), List.of(), values, null, "add|businesses");
        }
        List<ImportDtos.Change> changes = new ArrayList<>();
        if (!in.name.equals(existing.getName())) {
            changes.add(new ImportDtos.Change("name", existing.getName(), in.name));
        }
        if (in.order != null && in.order != existing.getDisplayOrder()) {
            changes.add(new ImportDtos.Change("displayOrder", existing.getDisplayOrder(), in.order));
        }
        if (in.active != null && in.active != existing.isActive()) {
            changes.add(new ImportDtos.Change("active", existing.isActive(), in.active));
        }
        String fingerprint = existing.getId() + "|" + existing.getVersion();
        if (changes.isEmpty()) {
            return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.UNCHANGED, key, List.of(),
                    List.of(), List.of(), values, existing.getId(), "same|" + fingerprint);
        }
        return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.CHANGE, key, changes,
                List.of(), List.of(), values, existing.getId(), "change|" + fingerprint);
    }

    private SettingsImportPlan.Row childRow(int rowNumber, String key, In in, BizInfo info,
                                            Child existing) {
        String flagName = AREAS.equals(in.list) ? "allowCrossAreaRead" : "isPublic";
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("list", in.list);
        values.put("businessCode", in.businessCode);
        values.put("code", in.code);
        values.put("name", in.name);
        values.put("displayOrder", in.order);
        values.put("active", in.active);
        values.put(flagName, in.flag);

        if (existing == null) {
            if (!info.active()) {
                return error(rowNumber, key, List.of(new ImportDtos.Issue("businessCode",
                        "INACTIVE", "사용하지 않는 사업에는 추가할 수 없습니다.")));
            }
            List<ImportDtos.Change> adds = new ArrayList<>();
            adds.add(new ImportDtos.Change("code", null, in.code));
            adds.add(new ImportDtos.Change("name", null, in.name));
            if (in.order != null) {
                adds.add(new ImportDtos.Change("displayOrder", null, in.order));
            }
            adds.add(new ImportDtos.Change("active", null, in.active == null || in.active));
            adds.add(new ImportDtos.Change(flagName, null, Boolean.TRUE.equals(in.flag)));
            return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.ADD, key, adds,
                    List.of(), List.of(), values, null,
                    "add|" + in.list + "|" + (info.id() == null ? "new" : info.id()));
        }
        List<ImportDtos.Change> changes = new ArrayList<>();
        if (!in.name.equals(existing.name())) {
            changes.add(new ImportDtos.Change("name", existing.name(), in.name));
        }
        if (in.order != null && in.order != existing.order()) {
            changes.add(new ImportDtos.Change("displayOrder", existing.order(), in.order));
        }
        if (in.active != null && in.active != existing.active()) {
            changes.add(new ImportDtos.Change("active", existing.active(), in.active));
        }
        if (in.flag != null && in.flag != existing.flag()) {
            changes.add(new ImportDtos.Change(flagName, existing.flag(), in.flag));
        }
        String fingerprint = existing.id() + "|" + existing.version();
        if (changes.isEmpty()) {
            return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.UNCHANGED, key, List.of(),
                    List.of(), List.of(), values, existing.id(), "same|" + fingerprint);
        }
        return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.CHANGE, key, changes,
                List.of(), List.of(), values, existing.id(), "change|" + fingerprint);
    }

    private static SettingsImportPlan.Row error(int rowNumber, String key,
                                                List<ImportDtos.Issue> issues) {
        String codes = issues.stream().map(ImportDtos.Issue::code).collect(Collectors.joining(","));
        return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.ERROR, key,
                List.of(), issues, List.of(), Map.of(), null, "error|" + codes);
    }

    private Map<String, Child> childrenOf(String list, Long businessId) {
        Map<String, Child> out = new HashMap<>();
        if (AREAS.equals(list)) {
            for (Area a : areaRepository.findByBusinessIdOrderByDisplayOrderAscIdAsc(businessId)) {
                out.putIfAbsent(a.getCode(), new Child(a.getId(), a.getVersion(), a.getName(),
                        a.getDisplayOrder(), a.isActive(), a.isAllowCrossAreaRead()));
            }
        } else {
            for (OrgUnit o : orgUnitRepository.findByBusinessIdOrderByDisplayOrderAscIdAsc(businessId)) {
                out.putIfAbsent(o.getCode(), new Child(o.getId(), o.getVersion(), o.getName(),
                        o.getDisplayOrder(), o.isActive(), o.isPublic()));
            }
        }
        return out;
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

    private static Integer parseOrder(Object raw, List<ImportDtos.Issue> issues) {
        if (raw == null) {
            return null;
        }
        long value;
        if (raw instanceof Integer i) {
            value = i;
        } else if (raw instanceof Long l) {
            value = l;
        } else {
            issues.add(new ImportDtos.Issue("displayOrder", "INVALID", "displayOrder는 정수여야 합니다."));
            return null;
        }
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            issues.add(new ImportDtos.Issue("displayOrder", "OUT_OF_RANGE", "범위를 벗어났습니다."));
            return null;
        }
        return (int) value;
    }

    private static Boolean parseBoolean(Object raw, String field, List<ImportDtos.Issue> issues) {
        if (raw != null && !(raw instanceof Boolean)) {
            issues.add(new ImportDtos.Issue(field, "INVALID", field + "은(는) true 또는 false여야 합니다."));
            return null;
        }
        return (Boolean) raw;
    }
}
