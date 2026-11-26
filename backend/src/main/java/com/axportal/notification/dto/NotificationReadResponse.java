package com.axportal.notification.dto;

/** 이번 요청으로 새로 읽음이 된 건수. 이미 읽었거나 남의 알림은 세지 않는다. */
public record NotificationReadResponse(int readCount) {
}
