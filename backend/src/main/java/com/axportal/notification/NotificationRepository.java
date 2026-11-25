package com.axportal.notification;

import com.axportal.notification.domain.Notification;
import java.time.OffsetDateTime;
import java.util.Collection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /** NTF01. 내 알림을 최신 순으로 읽는다. businessId가 없으면 모든 사업이다. */
    @Query("""
            SELECT n FROM Notification n
             WHERE n.userId = :userId
               AND (:businessId IS NULL OR n.businessId = :businessId)
               AND (:unreadOnly = false OR n.readAt IS NULL)
             ORDER BY n.createdAt DESC, n.id DESC
            """)
    Page<Notification> search(@Param("userId") Long userId,
                              @Param("businessId") Long businessId,
                              @Param("unreadOnly") boolean unreadOnly,
                              Pageable pageable);

    /** 헤더 배지용. 목록 필터(unreadOnly)와 관계없이 그 범위의 안 읽은 건수다. */
    @Query("""
            SELECT count(n) FROM Notification n
             WHERE n.userId = :userId
               AND n.readAt IS NULL
               AND (:businessId IS NULL OR n.businessId = :businessId)
            """)
    long countUnread(@Param("userId") Long userId, @Param("businessId") Long businessId);

    /** NTF02. 내 알림 중 아직 안 읽은 것만 읽음으로 바꾼다. 남의 id는 조건에서 걸러진다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Notification n SET n.readAt = :now
             WHERE n.userId = :userId AND n.readAt IS NULL AND n.id IN :ids
            """)
    int markRead(@Param("userId") Long userId,
                 @Param("ids") Collection<Long> ids,
                 @Param("now") OffsetDateTime now);

    /** NTF02 all:true. businessId가 있으면 그 사업의 알림만 처리한다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Notification n SET n.readAt = :now
             WHERE n.userId = :userId AND n.readAt IS NULL
               AND (:businessId IS NULL OR n.businessId = :businessId)
            """)
    int markAllRead(@Param("userId") Long userId,
                    @Param("businessId") Long businessId,
                    @Param("now") OffsetDateTime now);
}
