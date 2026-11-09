package com.axportal.user.domain;

/** 명세 15절 SignupApplication.status. 승인되면 신청은 PENDING 인 채로 끝나고 사용자가 ACTIVE 가 된다. */
public enum SignupApplicationStatus {
    PENDING,
    REJECTED
}