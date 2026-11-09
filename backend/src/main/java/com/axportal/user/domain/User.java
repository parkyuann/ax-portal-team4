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

    @Version
    @Column(nullable = false)
    private int version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    /** 첫 로그인으로 만들어지는 승인 대기 계정. 역할이 지정될 때까지 업무 화면에 들어갈 수 없음 */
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
}
