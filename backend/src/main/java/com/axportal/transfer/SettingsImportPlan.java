package com.axportal.transfer;

import java.util.List;
import java.util.Map;

/**
 * 설정 JSON을 현재 DB와 견줘 만든 계획(IMP06). 미리보기가 저장하고 적용이 같은 방식으로 다시 만든다.
 *
 * revision은 행 번호·키·판정과 종류별 지문(fingerprint)으로 만든 해시다. 지문에는 맞춰 본 기존
 * 항목의 상태가 들어 있어서, 미리보기 뒤에 계획에 영향을 주는 변경이 생기면 값이 달라진다.
 */
public record SettingsImportPlan(List<Row> rows, int added, int changed, int unchanged,
                                 int error, int warning, String revision) {

    /**
     * @param values        ADD·CHANGE 행의 적용 값. 그 밖의 행은 비어 있다
     * @param existingId    CHANGE·UNCHANGED 행의 기존 항목 id
     * @param fingerprint   판정에 쓴 기존 상태를 줄인 문자열. revision 계산에만 쓴다
     */
    public record Row(int rowNumber, ImportRowStatus status, String key,
                      List<ImportDtos.Change> changes, List<ImportDtos.Issue> errors,
                      List<ImportDtos.Issue> warnings, Map<String, Object> values,
                      Long existingId, String fingerprint) {
    }

    static SettingsImportPlan of(List<Row> rows) {
        int added = 0;
        int changed = 0;
        int unchanged = 0;
        int error = 0;
        int warning = 0;
        StringBuilder seed = new StringBuilder();
        for (Row row : rows) {
            switch (row.status()) {
                case ADD -> added++;
                case CHANGE -> changed++;
                case UNCHANGED -> unchanged++;
                case ERROR -> error++;
                case MISSING -> { }
            }
            if (!row.warnings().isEmpty()) {
                warning++;
            }
            seed.append(row.rowNumber()).append('|').append(row.key()).append('|')
                    .append(row.status()).append('|').append(row.fingerprint()).append('\n');
        }
        return new SettingsImportPlan(List.copyOf(rows), added, changed, unchanged, error, warning,
                CourseImportPlanner.sha256(seed.toString()));
    }

    public List<ImportDtos.RowResponse> responses() {
        return rows.stream()
                .map(row -> new ImportDtos.RowResponse(row.rowNumber(), row.status(), row.key(),
                        row.changes(), row.errors(), row.warnings()))
                .toList();
    }
}
