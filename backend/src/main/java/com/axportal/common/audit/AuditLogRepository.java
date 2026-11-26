package com.axportal.common.audit;

import java.time.OffsetDateTime;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    /**
     * OPS05 목록. 문자열과 사업 조건은 주지 않으면 거르지 않는다.
     * 기간은 서비스가 항상 값을 채워 보낸다. 시각 파라미터가 null이면 Postgres가 형식을
     * 정하지 못하는 일을 피하려는 것이다. 최신순이고 같은 시각이면 id가 큰 쪽이 먼저다.
     */
    @Query("""
            SELECT a FROM AuditLog a
             WHERE (:businessId IS NULL OR a.businessId = :businessId)
               AND (:action IS NULL OR a.action = :action)
               AND (:targetType IS NULL OR a.targetType = :targetType)
               AND (:targetId IS NULL OR a.targetId = :targetId)
               AND a.createdAt >= :from
               AND a.createdAt < :to
             ORDER BY a.createdAt DESC, a.id DESC
            """)
    Page<AuditLog> search(@Param("businessId") Long businessId,
                          @Param("action") String action,
                          @Param("targetType") String targetType,
                          @Param("targetId") String targetId,
                          @Param("from") OffsetDateTime from,
                          @Param("to") OffsetDateTime to,
                          Pageable pageable);
}