package com.axportal.lookup.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.OffsetDateTime;

@Entity
@Table(name = "org_units")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class OrgUnit {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "business_id", nullable = false)
    private Long businessId;

    @Column(nullable = false, length = 100)
    private String code;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @Column(nullable = false)
    private boolean active;

    /**
     * 운영이 끝난 조직. 다른 조직 리더도 보고 처리한다.
     * 담당자와 열람 전용에게는 보이지 않는다.
     * API_SPEC 은 같은 개념을 isPublic 으로 부른다. 용어 통일은 팀 확인 후.
     */
    @Column(name = "is_closed", nullable = false)
    private boolean closed;

    @Version
    @Column(nullable = false)
    private int version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
}
