package com.axportal.user.domain;

/** 명세 15절 User.status. 거절(REJECTED)은 이용 중지(INACTIVE)와 다르며 재신청할 수 있다. */
public enum UserStatus {
    PENDING, REJECTED, ACTIVE, INACTIVE

}
