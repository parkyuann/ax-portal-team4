package com.axportal.user.domain;

/** 위계는 ASSIGNEE(운영자) < LEADER < ADMIN. VIEWER 는 위계 밖의 열람 전용. */
public enum Role {
    ASSIGNEE, LEADER, ADMIN, VIEWER
}
