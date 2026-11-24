package com.axportal.lookup.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.OffsetDateTime;

@Entity
@Table(name = "areas")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class Area {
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

    /** 담당자가 자기 영역 밖의 할 일도 열람할 수 있는지 */
    @Column(name = "allow_cross_area_read", nullable = false)
    private boolean allowCrossAreaRead;

    @Version
    @Column(nullable = false)
    private int version = 1;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public static Area create(Long businessId, String code, String name,
                              boolean active, int displayOrder, boolean allowCrossAreaRead) {
        Area a = new Area();
        a.businessId = businessId;
        a.code = code;
        a.name = name;
        a.active = active;
        a.displayOrder = displayOrder;
        a.allowCrossAreaRead = allowCrossAreaRead;
        OffsetDateTime now = OffsetDateTime.now();
        a.createdAt = now;
        a.updatedAt = now;
        return a;
    }

    public void update(String name, Boolean active, Integer displayOrder, Boolean allowCrossAreaRead) {
        if (name != null) this.name = name;
        if (active != null) this.active = active;
        if (displayOrder != null) this.displayOrder = displayOrder;
        if (allowCrossAreaRead != null) this.allowCrossAreaRead = allowCrossAreaRead;
        this.updatedAt = OffsetDateTime.now();
    }
}
