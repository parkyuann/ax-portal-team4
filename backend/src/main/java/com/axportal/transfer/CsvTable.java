package com.axportal.transfer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 가져오기용 CSV 읽기. 외부 의존성 없이 필요한 만큼만 지원한다.
 *
 * 지원: UTF-8 BOM, 따옴표 칸 안의 쉼표·줄바꿈·이중 따옴표(""), CRLF·LF·CR 줄바꿈,
 * 빈 줄 건너뛰기, 칸 앞뒤 공백 제거.
 * 거부: 닫히지 않은 따옴표, 따옴표 칸이 아닌 곳의 따옴표, 닫는 따옴표 뒤의 문자,
 * 중복·빈 헤더, 헤더와 열 개수가 다른 행.
 *
 * 데이터 행 번호는 헤더 다음 첫 행이 2다(명세 ImportRow). 번호는 빈 줄을 뺀 행 순서로
 * 센다. 따옴표 안에 줄바꿈이 있어도 한 행이다.
 */
public final class CsvTable {

    private CsvTable() {
    }

    public record Table(List<String> columns, List<List<String>> records) {

        /** 열 이름의 위치. 없으면 -1. */
        public int indexOf(String column) {
            return columns.indexOf(column);
        }

        /** 그 행의 열 값. 열이 없으면 빈 문자열이다. */
        public String get(List<String> record, String column) {
            int index = columns.indexOf(column);
            return index < 0 ? "" : record.get(index);
        }
    }

    public static Table parse(String text) {
        String source = text.startsWith("\uFEFF") ? text.substring(1) : text;
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean inQuotes = false;
        boolean closed = false;

        int length = source.length();
        int i = 0;
        while (i < length) {
            char c = source.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < length && source.charAt(i + 1) == '"') {
                        cell.append('"');
                        i += 2;
                        continue;
                    }
                    inQuotes = false;
                    closed = true;
                    i++;
                    continue;
                }
                cell.append(c);
                i++;
                continue;
            }
            if (c == '"') {
                if (cell.length() != 0 || closed) {
                    throw new CsvFormatException("CSV의 따옴표 형식을 확인해 주세요.");
                }
                inQuotes = true;
                i++;
                continue;
            }
            if (c == ',') {
                endCell(row, cell);
                closed = false;
                i++;
                continue;
            }
            if (c == '\r' || c == '\n') {
                endCell(row, cell);
                closed = false;
                endRow(rows, row);
                row = new ArrayList<>();
                if (c == '\r' && i + 1 < length && source.charAt(i + 1) == '\n') {
                    i++;
                }
                i++;
                continue;
            }
            if (closed) {
                throw new CsvFormatException("CSV의 따옴표 형식을 확인해 주세요.");
            }
            cell.append(c);
            i++;
        }
        if (inQuotes) {
            throw new CsvFormatException("CSV의 따옴표 형식을 확인해 주세요.");
        }
        if (cell.length() > 0 || closed || !row.isEmpty()) {
            endCell(row, cell);
            endRow(rows, row);
        }

        if (rows.isEmpty()) {
            throw new CsvFormatException("CSV 헤더가 없습니다.");
        }
        List<String> columns = rows.remove(0);
        Set<String> seen = new HashSet<>();
        for (String column : columns) {
            if (column.isEmpty() || !seen.add(column)) {
                throw new CsvFormatException("헤더가 비었거나 중복되었습니다.");
            }
        }
        for (List<String> record : rows) {
            if (record.size() != columns.size()) {
                throw new CsvFormatException("헤더와 데이터 행의 열 개수가 다릅니다.");
            }
        }
        return new Table(List.copyOf(columns), rows);
    }

    private static void endCell(List<String> row, StringBuilder cell) {
        row.add(cell.toString().trim());
        cell.setLength(0);
    }

    /** 칸이 하나뿐이고 비어 있으면 빈 줄이므로 버린다. 쉼표만 있는 행은 남긴다. */
    private static void endRow(List<List<String>> rows, List<String> row) {
        if (row.size() == 1 && row.get(0).isEmpty()) {
            return;
        }
        rows.add(row);
    }
}
