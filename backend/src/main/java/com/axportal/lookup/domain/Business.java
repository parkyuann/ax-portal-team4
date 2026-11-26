package com.axportal.lookup.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

@Entity
@Table(name = "businesses")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class Business {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String code;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @Column(nullable = false)
    private boolean active;

    @Version
    @Column(nullable = false)
    private int version = 1;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public static Business create(String code, String name, boolean active, int displayOrder) {
        Business b = new Business();
        b.code = code;
        b.name = name;
        b.active = active;
        b.displayOrder = displayOrder;
        OffsetDateTime now = OffsetDateTime.now();
        b.createdAt = now;
        b.updatedAt = now;
        return b;
    }

    /** PATCH는 누락=유지다. null로 온 필드는 건드리지 않는다. */
    public void update(String name, Boolean active, Integer displayOrder) {
        if (name != null) this.name = name;
        if (active != null) this.active = active;
        if (displayOrder != null) this.displayOrder = displayOrder;
        this.updatedAt = OffsetDateTime.now();
    }
}
