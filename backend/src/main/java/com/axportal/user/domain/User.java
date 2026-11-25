package com.axportal.user.domain;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * 포털 사용자.
 * 사람 식별은 (provider, providerId). 이메일이 바뀌어도 같은 사람으로 본다.
 * 비밀번호 컬럼이 없음. 시험용 로그인은 공통 비밀번호를 환경변수에서 읽고,
 * Google 로그인은 비밀번호가 서버로 오지 않는다.
 */
@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(nullable = false, length = 254)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AuthProviderType provider;

    @Column(name = "provider_id", nullable = false, length = 255)
    private String providerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status;

    @Column(name = "org_unit_id")
    private Long orgUnitId;

    /** 읽기 전용 계정. 조회만 되고 쓰기 요청은 막는다. 열람용 데모 계정에 쓴다. */
    @Column(name = "read_only", nullable = false)
    private boolean readOnly;

    @Version
    @Column(nullable = false)
    private int version = 1;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    /**
     * 첫 로그인으로 만들어지는 승인 대기 계정.
     * 사전등록 인사 DB 연동(AUTH11)이 정해지면 그때 사용한다.
     */
    public static User createPending(AuthProviderType provider, String providerId, String email, String name) {
        User user = new User();
        user.provider = provider;
        user.providerId = providerId;
        user.email = email;
        user.name = name;
        user.status = UserStatus.PENDING;
        OffsetDateTime now = OffsetDateTime.now();
        user.createdAt = now;
        user.updatedAt = now;
        return user;
    }

    public boolean isActive() {
        return status == UserStatus.ACTIVE;
    }

    public boolean isInactive() {
        return status == UserStatus.INACTIVE;
    }

    /** 승인. 상태를 ACTIVE로 올리고 소속 조직을 지정한다. */
    public void approve(Long orgUnitId) {
        this.status = UserStatus.ACTIVE;
        this.orgUnitId = orgUnitId;
        this.updatedAt = OffsetDateTime.now();
    }

    /** 거절. 재신청할 수 있으므로 이용 중지(INACTIVE)와 구분. */
    public void reject() {
        this.status = UserStatus.REJECTED;
        this.updatedAt = OffsetDateTime.now();
    }

    /** 재신청. 거절 상태에서만 호출한다. */
    public void reapply() {
        this.status = UserStatus.PENDING;
        this.updatedAt = OffsetDateTime.now();
    }

    /**
     * USR04 소속 변경. null이면 어느 조직에도 속하지 않는다.
     * 관리자처럼 특정 조직에 매이지 않는 사람이 있다.
     */
    public void changeOrgUnit(Long orgUnitId) {
        this.orgUnitId = orgUnitId;
        this.updatedAt = OffsetDateTime.now();
    }

    /**
     * USR04 이용 재개. 승인(approve)과 달리 소속을 건드리지 않는다.
     * ACTIVE와 INACTIVE 사이만 오간다. PENDING을 여기로 올리면 승인 절차를 건너뛴다.
     */
    public void activate() {
        this.status = UserStatus.ACTIVE;
        this.updatedAt = OffsetDateTime.now();
    }

    /** USR04 이용 중지. 거절(reject)과 달리 재신청 대상이 아니다. */
    public void deactivate() {
        this.status = UserStatus.INACTIVE;
        this.updatedAt = OffsetDateTime.now();
    }

    /**
     * 이 행이 바뀌었다고 표시한다.
     *
     * 역할과 담당 영역은 다른 테이블에 있어, 그것만 고치면 users 행이 그대로라
     * @Version 이 오르지 않는다. 그러면 관리자 둘이 같은 사용자의 역할을 동시에
     * 바꿀 때 둘 다 저장에 성공하고 먼저 한 쪽의 변경이 사라진다.
     * 행을 건드려 두면 늦게 저장하는 쪽이 낙관적 잠금에 걸려 409가 된다.
     */
    public void markUpdated() {
        this.updatedAt = OffsetDateTime.now();
    }
}