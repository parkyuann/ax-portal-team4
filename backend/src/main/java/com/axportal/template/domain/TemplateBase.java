package com.axportal.template.domain;

/**
 * 할 일 마감의 기준점(명세 16절).
 *
 * START      과정 시작일 기준
 * END        과정 종료일 기준
 * CYCLE_END  월 주기마다 하나씩 생성하고 그 주기의 종료일 기준
 * ALWAYS     상시 업무. 마감이 없고 완료 처리도 없다
 */
public enum TemplateBase {
    START,
    END,
    CYCLE_END,
    ALWAYS
}
