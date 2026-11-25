package com.axportal.notification.dto;

import java.util.List;

/**
 * NTF02 요청. ids(1~100개)와 all 중 하나만 보낸다.
 * businessId는 all:true와 함께 보낼 때만 뜻이 있고, 그 사업의 안 읽은 알림만 처리한다.
 */
public record NotificationReadRequest(List<String> ids, Boolean all, String businessId) {
}
