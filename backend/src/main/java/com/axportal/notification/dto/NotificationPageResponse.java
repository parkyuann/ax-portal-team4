package com.axportal.notification.dto;

import java.util.List;
import org.springframework.data.domain.Page;

/** 명세 1.3 목록 응답에 안 읽은 건수를 더한 것. page는 1부터 센다. */
public record NotificationPageResponse(
        List<NotificationResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages,
        long unreadCount) {

    public static NotificationPageResponse of(Page<?> found, List<NotificationResponse> items,
                                              long unreadCount) {
        return new NotificationPageResponse(
                items,
                found.getNumber() + 1,
                found.getSize(),
                found.getTotalElements(),
                found.getTotalPages(),
                unreadCount);
    }
}
