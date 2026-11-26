package com.axportal.user.domain;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 가입 신청. 한 신청이 한 행이다.
 * 재신청은 기존 행을 고치지 않고 새 행을 넣어 거절 이력을 남긴다.
 * "최신 신청"은 applied_at 이 가장 늦은 행이다.
 */
@Entity
@Table(name = "signup_applications")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SignupApplication {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SignupApplicationStatus status;

    /** 신청자가 속하려는 조직. 최초 신청은 사전등록 정보에서 복사한다. */
    @Column(name = "org_unit_id")
    private Long orgUnitId;

    /** 신청으로 받을 수 있는 역할은 담당자뿐이다. 다른 역할은 관리자가 따로 부여한다. */
    @Enumerated(EnumType.STRING)
    @Column(name = "requested_role", nullable = false, length = 20)
    private Role requestedRole;

    @Column(name = "applied_at", nullable = false)
    private OffsetDateTime appliedAt;

    @Column(name = "reviewed_at")
    private OffsetDateTime reviewedAt;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "rejection_reason", length = 2000)
    private String rejectionReason;

    @Version
    @Column(nullable = false)
    private int version = 1;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    /** 새 신청. 최초 로그인과 재신청 둘 다 이걸로 만든다. */
    public static SignupApplication createPending(Long userId, Long orgUnitId) {
        SignupApplication application = new SignupApplication();
        application.userId = userId;
        application.status = SignupApplicationStatus.PENDING;
        application.orgUnitId = orgUnitId;
        application.requestedRole = Role.ASSIGNEE;
        OffsetDateTime now = OffsetDateTime.now();
        application.appliedAt = now;
        application.createdAt = now;
        return application;
    }

    /** 거절. 처리 시각·처리자·사유를 함께 채워야 DB CHECK 를 통과한다. */
    public void reject(Long reviewerId, String reason) {
        this.status = SignupApplicationStatus.REJECTED;
        this.reviewedAt = OffsetDateTime.now();
        this.reviewedBy = reviewerId;
        this.rejectionReason = reason;
    }

    public boolean isPending() {
        return status == SignupApplicationStatus.PENDING;
    }

    public boolean isRejected() {
        return status == SignupApplicationStatus.REJECTED;
    }
}