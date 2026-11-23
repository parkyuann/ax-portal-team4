package com.axportal.task.schedule;

/**
 * 마감을 당긴 사유(명세 16절 "원래 날짜와 사유 반환").
 *
 * 이름은 DB의 ck_tasks_shift_reasons 제약과 같아야 한다. tasks.shift_reasons에
 * 문자열 배열로 그대로 들어간다.
 */
public enum ShiftReason {
    SATURDAY,
    SUNDAY,
    PUBLIC_HOLIDAY,
    COMPANY_HOLIDAY
}