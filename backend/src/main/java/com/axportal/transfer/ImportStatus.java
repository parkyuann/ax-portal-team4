package com.axportal.transfer;

/** 가져오기 작업 상태(명세 ImportJob.status). EXPIRED는 저장하지 않고 조회할 때 계산한다. */
public enum ImportStatus {
    PREVIEW, APPLIED, CANCELLED, EXPIRED
}
