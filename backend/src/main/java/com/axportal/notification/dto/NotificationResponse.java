package com.axportal.notification.dto;

import com.axportal.notification.domain.Notification;
import java.time.OffsetDateTime;

/** 알림 한 건. id는 문자열이다(명세 1장). */
public record NotificationResponse(
        String id,
        String businessId,
        String kind,
        String title,
        String description,
        OffsetDateTime createdAt,
        boolean read,
        Target target) {

    /** 알림을 눌렀을 때 이동할 대상. 없으면 null이다. */
    public record Target(String type, String id) {
    }

    public static NotificationResponse from(Notification notification) {
        Target target = notification.getTargetType() == null
                ? null
                : new Target(notification.getTargetType().name(),
                        String.valueOf(notification.getTargetId()));
        return new NotificationResponse(
                String.valueOf(notification.getId()),
                notification.getBusinessId() == null ? null : String.valueOf(notification.getBusinessId()),
                notification.getKind().name(),
                notification.getTitle(),
                notification.getDescription(),
                notification.getCreatedAt(),
                notification.isRead(),
                target);
    }
}
