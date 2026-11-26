package com.axportal.transfer;

import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * import_rows 읽기·쓰기. jsonb 열을 JPA로 매핑하지 않고 JdbcTemplate으로 넣는다.
 * 1만 행을 배치로 넣기에도 이쪽이 낫다.
 */
@Component
@RequiredArgsConstructor
public class ImportRowStore {

    private static final int BATCH_SIZE = 500;
    private static final TypeReference<List<ImportDtos.Change>> CHANGES = new TypeReference<>() {
    };
    private static final TypeReference<List<ImportDtos.Issue>> ISSUES = new TypeReference<>() {
    };

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public record RowPage(List<ImportDtos.RowResponse> items, long total) {
    }

    public void saveAll(Long jobId, List<CourseImportPlan.PlannedRow> rows) {
        jdbc.batchUpdate("""
                INSERT INTO import_rows
                    (import_job_id, line_no, row_status, row_key, changes, errors, warnings)
                VALUES (?, ?, ?, ?, ?::jsonb, ?::jsonb, ?::jsonb)
                """, rows, BATCH_SIZE, (ps, row) -> {
            ps.setLong(1, jobId);
            if (row.rowNumber() == null) {
                ps.setNull(2, Types.INTEGER);
            } else {
                ps.setInt(2, row.rowNumber());
            }
            ps.setString(3, row.status().name());
            if (row.key() == null) {
                ps.setNull(4, Types.VARCHAR);
            } else {
                ps.setString(4, row.key());
            }
            ps.setString(5, objectMapper.writeValueAsString(row.changes()));
            ps.setString(6, objectMapper.writeValueAsString(row.errors()));
            ps.setString(7, objectMapper.writeValueAsString(row.warnings()));
        });
    }

    /** 설정 가져오기(IMP06)처럼 응답 모양 그대로 행을 저장한다. */
    public void saveResponses(Long jobId, List<ImportDtos.RowResponse> rows) {
        jdbc.batchUpdate("""
                INSERT INTO import_rows
                    (import_job_id, line_no, row_status, row_key, changes, errors, warnings)
                VALUES (?, ?, ?, ?, ?::jsonb, ?::jsonb, ?::jsonb)
                """, rows, BATCH_SIZE, (ps, row) -> {
            ps.setLong(1, jobId);
            if (row.rowNumber() == null) {
                ps.setNull(2, Types.INTEGER);
            } else {
                ps.setInt(2, row.rowNumber());
            }
            ps.setString(3, row.status().name());
            if (row.key() == null) {
                ps.setNull(4, Types.VARCHAR);
            } else {
                ps.setString(4, row.key());
            }
            ps.setString(5, objectMapper.writeValueAsString(row.changes()));
            ps.setString(6, objectMapper.writeValueAsString(row.errors()));
            ps.setString(7, objectMapper.writeValueAsString(row.warnings()));
        });
    }

    /** 행 번호 순으로 준다. 번호가 없는 누락 행은 맨 뒤에 들어온 순서대로 둔다. */
    public RowPage page(Long jobId, ImportRowStatus status, int page, int size) {
        List<Object> args = new ArrayList<>();
        args.add(jobId);
        String where = "WHERE import_job_id = ?";
        if (status != null) {
            where += " AND row_status = ?";
            args.add(status.name());
        } else {
            // 누락 과정은 rowStatus=MISSING으로 따로 조회한다(명세 IMP02)
            where += " AND row_status <> 'MISSING'";
        }
        Long total = jdbc.queryForObject(
                "SELECT count(*) FROM import_rows " + where, Long.class, args.toArray());

        args.add(size);
        args.add((long) (page - 1) * size);
        List<ImportDtos.RowResponse> items = jdbc.query("""
                SELECT line_no, row_status, row_key, changes::text, errors::text, warnings::text
                  FROM import_rows
                """ + where + """

                 ORDER BY line_no NULLS LAST, id
                 LIMIT ? OFFSET ?
                """, (rs, index) -> new ImportDtos.RowResponse(
                (Integer) rs.getObject("line_no"),
                ImportRowStatus.valueOf(rs.getString("row_status")),
                rs.getString("row_key"),
                read(rs.getString(4), CHANGES),
                read(rs.getString(5), ISSUES),
                read(rs.getString(6), ISSUES)), args.toArray());
        return new RowPage(items, total == null ? 0 : total);
    }

    /** 열이 비어 있으면(null) 빈 목록으로 본다. */
    private <T> List<T> read(String json, TypeReference<List<T>> type) {
        return json == null ? List.of() : objectMapper.readValue(json, type);
    }
}
