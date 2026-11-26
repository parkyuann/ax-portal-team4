package com.axportal.transfer;

import java.util.List;
import java.util.Map;

/** 설정 내보내기 파일(명세 IMP05). formatVersion은 records 형식이 바뀔 때 올린다. */
public record ExportBundle(
        int formatVersion,
        String kind,
        String exportedAt,
        List<Map<String, Object>> records) {
}
