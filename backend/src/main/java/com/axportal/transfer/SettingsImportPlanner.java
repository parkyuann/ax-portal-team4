package com.axportal.transfer;

import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * 설정 가져오기(IMP06) 파일 묶음을 읽고 종류별 처리기에 넘긴다.
 *
 * 묶음은 내보내기(IMP05)가 만드는 형식이다. formatVersion 1, kind(요청과 같아야 한다),
 * exportedAt, records 외의 최상위 필드는 거부한다. 파일 전체의 문제는 SettingsFormatException,
 * 행 하나의 문제는 처리기가 ERROR 행으로 돌려준다.
 */
@Component
public class SettingsImportPlanner {

    static final int MAX_RECORDS = 10_000;
    private static final Set<String> BUNDLE_FIELDS =
            Set.of("formatVersion", "kind", "exportedAt", "records");

    private final ObjectMapper objectMapper;
    private final Map<ImportKind, SettingsKindHandler> handlers;

    public SettingsImportPlanner(ObjectMapper objectMapper, List<SettingsKindHandler> handlers) {
        this.objectMapper = objectMapper;
        this.handlers = handlers.stream()
                .collect(Collectors.toMap(SettingsKindHandler::kind, handler -> handler));
    }

    boolean supports(ImportKind kind) {
        return handlers.containsKey(kind);
    }

    SettingsKindHandler handler(ImportKind kind) {
        return handlers.get(kind);
    }

    public SettingsImportPlan plan(Long actorId, ImportKind kind, String text) {
        return handlers.get(kind).plan(actorId, records(kind, text));
    }

    private List<Map<String, Object>> records(ImportKind kind, String text) {
        Object root;
        try {
            root = objectMapper.readValue(text.startsWith("\uFEFF") ? text.substring(1) : text,
                    Object.class);
        } catch (RuntimeException e) {
            throw new SettingsFormatException("JSON 파일이 손상되었습니다.");
        }
        if (!(root instanceof Map<?, ?> bundle)) {
            throw new SettingsFormatException("JSON 최상위는 객체여야 합니다.");
        }
        for (Object field : bundle.keySet()) {
            if (!BUNDLE_FIELDS.contains(field)) {
                throw new SettingsFormatException("지원하지 않는 묶음 형식입니다.");
            }
        }
        if (!(bundle.get("formatVersion") instanceof Integer version) || version != 1) {
            throw new SettingsFormatException("formatVersion 1만 지원합니다.");
        }
        if (!kind.name().toLowerCase(Locale.ROOT).equals(bundle.get("kind"))) {
            throw new SettingsFormatException("파일의 kind가 요청한 kind와 다릅니다.");
        }
        if (!(bundle.get("exportedAt") instanceof String exportedAt) || exportedAt.isBlank()) {
            throw new SettingsFormatException("exportedAt이 필요합니다.");
        }
        try {
            OffsetDateTime.parse(exportedAt);
        } catch (DateTimeParseException e) {
            throw new SettingsFormatException("exportedAt 형식이 올바르지 않습니다.");
        }
        if (!(bundle.get("records") instanceof List<?> list)) {
            throw new SettingsFormatException("records는 배열이어야 합니다.");
        }
        if (list.isEmpty() || list.size() > MAX_RECORDS) {
            throw new SettingsFormatException("records는 1~" + MAX_RECORDS + "건이어야 합니다.");
        }

        List<Map<String, Object>> out = new ArrayList<>(list.size());
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> map)) {
                throw new SettingsFormatException("records의 각 항목은 객체여야 합니다.");
            }
            Map<String, Object> record = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                record.put(String.valueOf(entry.getKey()), entry.getValue());
            }
            out.add(record);
        }
        return out;
    }
}
