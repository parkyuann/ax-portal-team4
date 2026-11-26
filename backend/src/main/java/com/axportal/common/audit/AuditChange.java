package com.axportal.common.audit;

/** 명세 15절 AuditLog.changes의 한 항목. 모르는 쪽 값은 null이다. */
public record AuditChange(String field, String before, String after) {
}
