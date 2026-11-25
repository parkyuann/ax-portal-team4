package com.axportal.notification.domain;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 포털 알림함의 한 건. 받는 사람(userId)의 것만 보이고 읽음 표시도 그 사람만 한다.
 *
 * 마감 알림(alerts)과 따로 둔다. 마감 알림은 (할 일, 단계, 수신자, 날짜)가 유일 키라
 * 종류가 다른 소식을 같은 표에 담을 수 없다.
 */
@Entity
@Table(name = "notifications")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Notification {

    private static final int TITLE_MAX = 200;
    private static final int DESCRIPTION_MAX = 1000;

    public enum Kind {
        /** 내가 완료한 할 일을 리더가 확인함 */
        APPROVED,
        /** 기간 공지. 아직 만들어지지 않는다 */
        ANNOUNCEMENT,
        /** 나를 대리인으로 지정함. 아직 만들어지지 않는다 */
        DELEGATE,
        /** 내가 과정 담당으로 새로 배정됨 */
        ASSIGNED
    }

    public enum TargetType {
        TASK,
        COURSE,
        DELEGATION
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "business_id")
    private Long businessId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Kind kind;

    @Column(nullable = false, length = TITLE_MAX)
    private String title;

    @Column(length = DESCRIPTION_MAX)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", length = 20)
    private TargetType targetType;

    @Column(name = "target_id")
    private Long targetId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "read_at")
    private OffsetDateTime readAt;

    /** 제목과 보조 문구가 열 길이를 넘으면 잘라서 저장이 깨지지 않게 한다. */
    public static Notification of(Long userId, Long businessId, Kind kind, String title,
                                  String description, TargetType targetType, Long targetId) {
        Notification notification = new Notification();
        notification.userId = userId;
        notification.businessId = businessId;
        notification.kind = kind;
        notification.title = cut(title, TITLE_MAX);
        notification.description = description == null ? null : cut(description, DESCRIPTION_MAX);
        notification.targetType = targetType;
        notification.targetId = targetId;
        notification.createdAt = OffsetDateTime.now();
        return notification;
    }

    public boolean isRead() {
        return readAt != null;
    }

    private static String cut(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
