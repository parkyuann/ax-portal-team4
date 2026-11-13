package com.axportal.user.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * 한 사람이 여러 역할을 가질 수 있음.
 * scopeType 에 맞는 컬럼 하나만 값을 가진다 (DB CHECK 제약).
 *   GLOBAL   -> 둘 다 null
 *   ORG_UNIT -> scopeOrgUnitId
 *   AREA     -> scopeAreaId
 */
@Entity
@Table(name = "user_roles")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserRole {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)


    @Column(nullable = false, length = 20)
    private Role role;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope_type", nullable = false, length = 20)
    private ScopeType scopeType;

    @Column(name = "scope_org_unit_id")
    private Long scopeOrgUnitId;

    /** 영역 범위 리더의 담당 영역. 가입 승인 범위 판정에 쓴다. */
    @Column(name = "scope_area_id")
    private Long scopeAreaId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    /** scopeType 에 맞는 컬럼에만 값을 넣는다. DB CHECK 제약과 같은 규칙. */
    public static UserRole of(Long userId, Role role, ScopeType scopeType, Long scopeId) {
        UserRole userRole = new UserRole();
        userRole.userId = userId;
        userRole.role = role;
        userRole.scopeType = scopeType;
        switch (scopeType) {
            case ORG_UNIT -> userRole.scopeOrgUnitId = scopeId;
            case AREA -> userRole.scopeAreaId = scopeId;
            case GLOBAL -> { }
        }
        userRole.createdAt = OffsetDateTime.now();
        return userRole;
    }

    /** 전체 범위 관리자인지. 사용자 승인과 공휴일 관리 등 관리자 전용 기능이 같은 기준을 쓰도록 한 곳에 둔다. */
    public boolean isGlobalAdmin() {
        return role == Role.ADMIN && scopeType == ScopeType.GLOBAL;
    }

    /** scopeType 에 맞는 값 하나만 반환한다. */
    public Long scopeId() {
        return switch (scopeType) {
            case ORG_UNIT -> scopeOrgUnitId;
            case AREA -> scopeAreaId;
            case GLOBAL -> null;
        };
    }
}