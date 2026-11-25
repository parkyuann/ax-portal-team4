package com.axportal.transfer;

import com.axportal.ask.AskAnswerThreshold;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** F26 설정 테이블의 이전 가능한 값. 운영 환경변수와 예약 작업의 상태는 여기서 다루지 않는다. */
@Component
@RequiredArgsConstructor
class PortableSettings {

    private static final Set<String> KEYS = Set.of("allowed_domains", "confidence_threshold",
            "due_soon_days", "digest_send_time", "alert_channel", AskAnswerThreshold.SETTING_KEY);
    private static final Set<String> FIELDS = Set.of("settingKey", "settingValue");
    private static final String ROW_KEY_PREFIX = "setting:";

    private final JdbcClient jdbc;

    List<Map<String, Object>> exportRecords() {
        return current().stream()
                .map(setting -> record(setting.key(), setting.value()))
                .toList();
    }

    Map<Integer, SettingsImportPlan.Row> planRows(List<Map<String, Object>> records) {
        var positions = IntStream.range(0, records.size())
                .filter(index -> records.get(index).keySet().stream().anyMatch(FIELDS::contains))
                .boxed()
                .toList();
        if (positions.isEmpty()) {
            return Map.of();
        }
        var existing = current().stream().collect(Collectors.toMap(Setting::key, Function.identity()));
        var occurrences = positions.stream()
                .map(index -> records.get(index).get("settingKey"))
                .filter(key -> key instanceof String)
                .map(String.class::cast)
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        return positions.stream().collect(Collectors.toMap(Function.identity(),
                index -> planRow(index + 2, records.get(index), existing, occurrences)));
    }

    boolean owns(SettingsImportPlan.Row row) {
        return row.key() != null && row.key().startsWith(ROW_KEY_PREFIX);
    }

    void apply(Long actorId, SettingsImportPlan.Row row) {
        String key = (String) row.values().get("settingKey");
        String value = (String) row.values().get("settingValue");
        int affected;
        if (row.status() == ImportRowStatus.ADD) {
            affected = jdbc.sql("""
                    INSERT INTO settings (setting_key, setting_value, updated_by)
                    VALUES (:key, :value, :actor)
                    ON CONFLICT (setting_key) DO NOTHING
                    """).param("key", key).param("value", value).param("actor", actorId).update();
        } else {
            affected = jdbc.sql("""
                    UPDATE settings
                    SET setting_value = :value, version = version + 1,
                        updated_by = :actor, updated_at = now()
                    WHERE setting_key = :key AND version = :version AND setting_value = :before
                    """).param("key", key).param("value", value).param("actor", actorId)
                    .param("version", row.values().get("version"))
                    .param("before", row.changes().getFirst().before())
                    .update();
        }
        if (affected != 1) {
            throw new ApiException(ErrorCode.PREVIEW_STALE);
        }
    }

    private List<Setting> current() {
        return jdbc.sql("""
                SELECT setting_key, setting_value, version
                FROM settings WHERE setting_key IN (:keys)
                ORDER BY setting_key
                """).param("keys", KEYS)
                .query((rs, rowNum) -> new Setting(rs.getString(1), rs.getString(2), rs.getInt(3)))
                .list();
    }

    private SettingsImportPlan.Row planRow(int rowNumber, Map<String, Object> input,
                                          Map<String, Setting> existing,
                                          Map<String, Long> occurrences) {
        if (!(input.get("settingKey") instanceof String key) || !KEYS.contains(key)) {
            return error(rowNumber, null, "settingKey", "NOT_PORTABLE", "이전할 수 없는 설정 항목입니다.");
        }
        String rowKey = ROW_KEY_PREFIX + key;
        if (!FIELDS.containsAll(input.keySet())) {
            return error(rowNumber, rowKey, "record", "UNKNOWN_FIELD", "알 수 없는 필드가 있습니다.");
        }
        if (occurrences.getOrDefault(key, 0L) > 1) {
            return error(rowNumber, rowKey, "settingKey", "DUPLICATE", "파일에 같은 설정이 여러 번 있습니다.");
        }
        if (!(input.get("settingValue") instanceof String value) || value.length() > 2000
                || value.indexOf('\0') >= 0) {
            return error(rowNumber, rowKey, "settingValue", "INVALID", "설정값은 2000자 이하의 문자열이어야 합니다.");
        }

        if (AskAnswerThreshold.SETTING_KEY.equals(key) && !AskAnswerThreshold.isValid(value)) {
            return error(rowNumber, rowKey, "settingValue", "INVALID", "바로 답 기준값은 0~1 사이의 소수 6자리 이하 값이어야 합니다.");
        }

        Setting old = existing.get(key);
        String incoming = CourseImportPlanner.sha256(value);
        if (old == null) {
            return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.ADD, rowKey,
                    List.of(new ImportDtos.Change("settingValue", null, value)), List.of(),
                    List.of(), record(key, value), null, "new|" + incoming);
        }
        String fingerprint = old.version() + "|" + CourseImportPlanner.sha256(old.value()) + "|" + incoming;
        if (old.value().equals(value)) {
            return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.UNCHANGED, rowKey,
                    List.of(), List.of(), List.of(), Map.of(), null, fingerprint);
        }
        return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.CHANGE, rowKey,
                List.of(new ImportDtos.Change("settingValue", old.value(), value)), List.of(), List.of(),
                Map.of("settingKey", key, "settingValue", value, "version", old.version()),
                null, fingerprint);
    }

    private Map<String, Object> record(String key, String value) {
        return Map.of("settingKey", key, "settingValue", value);
    }

    private SettingsImportPlan.Row error(int rowNumber, String key, String field,
                                        String code, String message) {
        return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.ERROR, key, List.of(),
                List.of(new ImportDtos.Issue(field, code, message)), List.of(), Map.of(), null, code);
    }

    private record Setting(String key, String value, int version) {
    }
}
