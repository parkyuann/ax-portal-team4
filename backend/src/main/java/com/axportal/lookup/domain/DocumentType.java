package com.axportal.lookup.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.OffsetDateTime;

@Entity
@Table(name = "document_types")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class DocumentType {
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

    @Version
    @Column(nullable = false)
    private int version = 1;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public static DocumentType create(Long businessId, String code, String name,
                                      boolean active, int displayOrder) {
        DocumentType d = new DocumentType();
        d.businessId = businessId;
        d.code = code;
        d.name = name;
        d.active = active;
        d.displayOrder = displayOrder;
        OffsetDateTime now = OffsetDateTime.now();
        d.createdAt = now;
        d.updatedAt = now;
        return d;
    }

    public void update(String name, Boolean active, Integer displayOrder) {
        if (name != null) this.name = name;
        if (active != null) this.active = active;
        if (displayOrder != null) this.displayOrder = displayOrder;
        this.updatedAt = OffsetDateTime.now();
    }
}