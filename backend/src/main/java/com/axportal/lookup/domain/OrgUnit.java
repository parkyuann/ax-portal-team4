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

    /** 운영이 끝나 모든 리더에게 공개되는 조직. 운영팀 자료와 명세의 public 과 같은 값이다. */
    @Column(name = "is_public", nullable = false)
    private boolean isPublic;

    @Version
    @Column(nullable = false)
    private int version = 1;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public static OrgUnit create(Long businessId, String code, String name,
                                 boolean active, int displayOrder, boolean isPublic) {
        OrgUnit o = new OrgUnit();
        o.businessId = businessId;
        o.code = code;
        o.name = name;
        o.active = active;
        o.displayOrder = displayOrder;
        o.isPublic = isPublic;
        OffsetDateTime now = OffsetDateTime.now();
        o.createdAt = now;
        o.updatedAt = now;
        return o;
    }

    public void update(String name, Boolean active, Integer displayOrder, Boolean isPublic) {
        if (name != null) this.name = name;
        if (active != null) this.active = active;
        if (displayOrder != null) this.displayOrder = displayOrder;
        if (isPublic != null) this.isPublic = isPublic;
        this.updatedAt = OffsetDateTime.now();
    }
}
