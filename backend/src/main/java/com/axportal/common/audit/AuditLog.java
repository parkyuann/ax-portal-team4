package com.axportal.common.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 감사 기록. 추가만 하고 수정·삭제하지 않는다.
 */
@Entity
@Table(name = "audit_logs")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "business_id")
    private Long businessId;

    @Column(nullable = false, length = 100)
    private String action;

    @Column(name = "target_type", nullable = false, length = 50)
    private String targetType;

    @Column(name = "target_id", nullable = false, length = 100)
    private String targetId;

    @Column(name = "actor_id")
    private Long actorId;

    /**
     * 그 동작에 딸린 값. Postgres jsonb다.
     *
     * 무엇을 어떻게 바꿨는지 전부 적는 자리가 아니다. 남겨야 할 항목만 골라 담는다.
     * 예를 들어 문서 삭제는 사유만 넣는다. 제목이나 파일명을 여기에 적으면 지우려던
     * 내용이 감사 표에 그대로 남는다(명세 DOC07).
     *
     * Map으로 둔 이유는 Hibernate가 Jackson으로 직렬화하게 하려는 것이다. 문자열로
     * 두면 JSON 문자열을 한 번 더 감싸는 판이 있어 값이 어긋난다.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "changes")
    private Map<String, String> changes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    /** businessId는 사업과 무관한 기록(휴무일, 인증, 가입 신청 처리)이면 null이다. */
    public static AuditLog of(Long businessId, String action, String targetType,
                              String targetId, Long actorId) {
        return of(businessId, action, targetType, targetId, actorId, null);
    }

    public static AuditLog of(Long businessId, String action, String targetType,
                              String targetId, Long actorId, Map<String, String> changes) {
        AuditLog log = new AuditLog();
        log.businessId = businessId;
        log.action = action;
        log.targetType = targetType;
        log.targetId = targetId;
        log.actorId = actorId;
        log.changes = changes;
        log.createdAt = OffsetDateTime.now();
        return log;
    }
}