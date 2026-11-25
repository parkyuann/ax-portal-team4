package com.axportal.transfer;

import com.axportal.holiday.Holiday;
import com.axportal.holiday.HolidayRepository;
import com.axportal.holiday.HolidayService;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * settings 가져오기. 회사 휴무일(MANUAL)과 이전 가능한 공통 설정을 다룬다.
 *
 * 키는 날짜다. 날짜가 비어 있으면 추가, 같은 날짜의 직접 입력 휴무일이 이름까지 같으면 그대로,
 * 이름만 다르면 변경이다. API 공휴일만 있는 날짜는 서비스(addManual)가 거절하는 것과 같이 오류다.
 * 파일에 없는 휴무일은 건드리지 않는다.
 */
@Component
@RequiredArgsConstructor
public class SettingsValueImportHandler implements SettingsKindHandler {

    private static final Set<String> FIELDS = Set.of("date", "name", "source");
    // 명세 OPS01의 연도 범위. HolidayService와 같다
    private static final int MIN_YEAR = 2000;
    private static final int MAX_YEAR = 2100;
    private static final int MAX_NAME = 200;

    private final HolidayRepository holidayRepository;
    private final HolidayService holidayService;
    private final PortableSettings portableSettings;

    @Override
    public ImportKind kind() {
        return ImportKind.SETTINGS;
    }

    @Override
    public SettingsImportPlan plan(Long actorId, List<Map<String, Object>> records) {
        int size = records.size();
        Map<Integer, SettingsImportPlan.Row> settings = portableSettings.planRows(records);
        LocalDate[] dates = new LocalDate[size];
        String[] names = new String[size];
        List<List<ImportDtos.Issue>> issues = new ArrayList<>(size);
        Map<LocalDate, Integer> occurrences = new HashMap<>();

        for (int i = 0; i < size; i++) {
            if (settings.containsKey(i)) {
                issues.add(List.of());
                continue;
            }
            Map<String, Object> record = records.get(i);
            List<ImportDtos.Issue> found = new ArrayList<>();
            for (String field : record.keySet()) {
                if (!FIELDS.contains(field)) {
                    found.add(new ImportDtos.Issue(field, "UNKNOWN_FIELD", "알 수 없는 필드입니다."));
                }
            }
            dates[i] = parseDate(record.get("date"), found);
            names[i] = parseName(record.get("name"), found);
            Object source = record.get("source");
            if (source != null && !"MANUAL".equals(source)) {
                found.add(new ImportDtos.Issue("source", "NOT_APPLICABLE",
                        "직접 입력한 휴무일(MANUAL)만 가져올 수 있습니다."));
            }
            issues.add(found);
            if (dates[i] != null) {
                occurrences.merge(dates[i], 1, Integer::sum);
            }
        }
        for (int i = 0; i < size; i++) {
            if (dates[i] != null && occurrences.get(dates[i]) > 1) {
                issues.get(i).add(new ImportDtos.Issue("date", "DUPLICATE",
                        "파일에 같은 날짜가 여러 번 있습니다."));
            }
        }

        Map<LocalDate, List<Holiday>> existing = existingByDate(occurrences.keySet());
        List<SettingsImportPlan.Row> rows = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            var setting = settings.get(i);
            rows.add(setting == null ? row(i + 2, dates[i], names[i], issues.get(i), existing) : setting);
        }
        return SettingsImportPlan.of(rows);
    }

    @Override
    public Applied apply(Long actorId, SettingsImportPlan plan, Set<String> keepKeys) {
        int added = 0;
        int changed = 0;
        for (SettingsImportPlan.Row row : plan.rows()) {
            if (row.status() == ImportRowStatus.ADD) {
                applyRow(actorId, row);
                added++;
            } else if (row.status() == ImportRowStatus.CHANGE && !keepKeys.contains(row.key())) {
                applyRow(actorId, row);
                changed++;
            }
        }
        return new Applied(added, changed);
    }

    private void applyRow(Long actorId, SettingsImportPlan.Row row) {
        if (portableSettings.owns(row)) {
            portableSettings.apply(actorId, row);
            return;
        }
        String name = (String) row.values().get("name");
        if (row.status() == ImportRowStatus.ADD) {
            holidayService.addManual(actorId, LocalDate.parse((String) row.values().get("date")), name);
        } else {
            holidayService.renameManual(actorId, row.existingId(), name);
        }
    }

    private SettingsImportPlan.Row row(int rowNumber, LocalDate date, String name,
                                       List<ImportDtos.Issue> issues,
                                       Map<LocalDate, List<Holiday>> existing) {
        String key = date == null ? null : date.toString();
        if (!issues.isEmpty()) {
            return error(rowNumber, key, issues);
        }
        List<Holiday> found = existing.getOrDefault(date, List.of());
        Holiday manual = found.stream()
                .filter(h -> h.getSource() == Holiday.Source.MANUAL).findFirst().orElse(null);
        boolean api = found.stream().anyMatch(h -> h.getSource() == Holiday.Source.API);
        Map<String, Object> values = Map.of("date", key, "name", name);

        if (manual == null) {
            if (api) {
                return error(rowNumber, key, List.of(new ImportDtos.Issue("date",
                        "HOLIDAY_ALREADY_EXISTS", "이미 공휴일로 등록된 날짜입니다.")));
            }
            return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.ADD, key,
                    List.of(new ImportDtos.Change("date", null, key),
                            new ImportDtos.Change("name", null, name),
                            new ImportDtos.Change("source", null, "MANUAL")),
                    List.of(), List.of(), values, null, "add|" + name);
        }
        String fingerprint = manual.getId() + "|" + manual.getName() + "|" + api + "|" + name;
        if (manual.getName().equals(name)) {
            return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.UNCHANGED, key,
                    List.of(), List.of(), List.of(), values, manual.getId(), "same|" + fingerprint);
        }
        return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.CHANGE, key,
                List.of(new ImportDtos.Change("name", manual.getName(), name)),
                List.of(), List.of(), values, manual.getId(), "change|" + fingerprint);
    }

    private static SettingsImportPlan.Row error(int rowNumber, String key,
                                                List<ImportDtos.Issue> issues) {
        String codes = issues.stream().map(ImportDtos.Issue::code).collect(Collectors.joining(","));
        return new SettingsImportPlan.Row(rowNumber, ImportRowStatus.ERROR, key,
                List.of(), issues, List.of(), Map.of(), null, "error|" + codes);
    }

    private Map<LocalDate, List<Holiday>> existingByDate(Set<LocalDate> dates) {
        if (dates.isEmpty()) {
            return Map.of();
        }
        return holidayRepository
                .findByDateBetween(Collections.min(dates), Collections.max(dates)).stream()
                .collect(Collectors.groupingBy(Holiday::getDate));
    }

    private static LocalDate parseDate(Object raw, List<ImportDtos.Issue> issues) {
        if (!(raw instanceof String text) || text.isBlank()) {
            issues.add(new ImportDtos.Issue("date", "REQUIRED", "date가 필요합니다."));
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(text.trim());
            if (date.getYear() < MIN_YEAR || date.getYear() > MAX_YEAR) {
                issues.add(new ImportDtos.Issue("date", "INVALID",
                        MIN_YEAR + "~" + MAX_YEAR + "년 사이여야 합니다."));
                return null;
            }
            return date;
        } catch (DateTimeParseException e) {
            issues.add(new ImportDtos.Issue("date", "INVALID", "날짜는 yyyy-MM-dd 형식이어야 합니다."));
            return null;
        }
    }

    private static String parseName(Object raw, List<ImportDtos.Issue> issues) {
        if (!(raw instanceof String text) || text.isBlank()) {
            issues.add(new ImportDtos.Issue("name", "REQUIRED", "name이 필요합니다."));
            return null;
        }
        String name = text.strip();
        if (name.length() > MAX_NAME) {
            issues.add(new ImportDtos.Issue("name", "TOO_LONG", MAX_NAME + "자 이하여야 합니다."));
            return null;
        }
        return name;
    }
}
