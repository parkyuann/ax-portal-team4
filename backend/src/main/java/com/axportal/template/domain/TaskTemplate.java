package com.axportal.template.domain;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 할 일 템플릿. 과정을 만들 때 이 정의대로 할 일을 찍어낸다.
 *
 * 템플릿을 고치면 이미 만든 미완료 할 일에도 반영한다(운영 Q&A 23, TemplateTaskSync).
 * 명세 TPL04의 "이후 등록하는 과정부터 반영"보다 운영 Q&A가 우선이다. 완료된 할 일은
 * 그대로 둔다. tasks가 생성 시점의 값을 복사해 두기 때문에 따로 맞춰 주어야 한다.
 *
 * 컬럼명이 API 모델과 다르다. DB가 먼저 정해졌고 예약어·모호한 이름을 피한 결과다.
 *   key → template_key,  base → base_type,  offset → offset_days,  system → system_name
 */
@Entity
@Table(name = "task_templates")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TaskTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "business_id", nullable = false)
    private Long businessId;

    /** 사업 안에서 유일하다. 가져오기가 이 값으로 기존 행을 찾는다. */
    @Column(name = "template_key", nullable = false, length = 100)
    private String templateKey;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(nullable = false, length = 100)
    private String stage;

    @Column(name = "area_id", nullable = false)
    private Long areaId;

    /** Postgres text[]. 기본 매핑으로는 붙지 않아 배열 타입을 지정한다. */
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "tags", nullable = false)
    private List<String> tags = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    @Column(name = "base_type", nullable = false, length = 20)
    private TemplateBase baseType;

    @Column(name = "offset_days", nullable = false)
    private int offsetDays;

    /** 장기 과정의 offset. null이면 offsetDays를 쓴다(명세 16절). */
    @Column(name = "offset_days_long")
    private Integer offsetDaysLong;

    /** 단기 과정의 offset. null이면 offsetDays를 쓴다. */
    @Column(name = "offset_days_short")
    private Integer offsetDaysShort;

    @Column(length = 200)
    private String performer;

    @Column(name = "system_name", length = 200)
    private String systemName;

    @Column(name = "document_id")
    private Long documentId;

    @Column(name = "needs_review", nullable = false)
    private boolean needsReview;

    @Column(nullable = false)
    private boolean active;

    @Version
    @Column(nullable = false)
    private int version = 1;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public static TaskTemplate create(Long businessId, String templateKey, String name,
                                      String stage, Long areaId, List<String> tags,
                                      TemplateBase baseType, int offsetDays,
                                      Integer offsetDaysLong, Integer offsetDaysShort,
                                      String performer, String systemName, Long documentId,
                                      boolean needsReview, boolean active) {
        TaskTemplate template = new TaskTemplate();
        template.businessId = businessId;
        template.templateKey = templateKey;
        template.name = name;
        template.stage = stage;
        template.areaId = areaId;
        template.tags = tags == null ? new ArrayList<>() : new ArrayList<>(tags);
        template.baseType = baseType;
        template.offsetDays = offsetDays;
        template.offsetDaysLong = offsetDaysLong;
        template.offsetDaysShort = offsetDaysShort;
        template.performer = performer;
        template.systemName = systemName;
        template.documentId = documentId;
        template.needsReview = needsReview;
        template.active = active;
        OffsetDateTime now = OffsetDateTime.now();
        template.createdAt = now;
        template.updatedAt = now;
        return template;
    }

    /**
     * 과정 길이에 맞는 offset(명세 16절 "LONG/SHORT 개별 offset이 null이면 기본 offset").
     * 할 일 생성이 쓴다.
     */
    public int offsetFor(boolean longCourse) {
        Integer specific = longCourse ? offsetDaysLong : offsetDaysShort;
        return specific == null ? offsetDays : specific;
    }

    public void rename(String name) {
        this.name = name;
        touch();
    }

    public void changeStage(String stage) {
        this.stage = stage;
        touch();
    }

    public void changeArea(Long areaId) {
        this.areaId = areaId;
        touch();
    }

    public void changeTags(List<String> tags) {
        this.tags = tags == null ? new ArrayList<>() : new ArrayList<>(tags);
        touch();
    }

    public void changeBase(TemplateBase baseType) {
        this.baseType = baseType;
        touch();
    }

    public void changeOffsets(int offsetDays, Integer offsetDaysLong, Integer offsetDaysShort) {
        this.offsetDays = offsetDays;
        this.offsetDaysLong = offsetDaysLong;
        this.offsetDaysShort = offsetDaysShort;
        touch();
    }

    /** null이면 해제한다(명세 TPL04 "명시 null로 해제 가능"). */
    public void changePerformer(String performer) {
        this.performer = performer;
        touch();
    }

    /** null이면 해제한다. */
    public void changeSystemName(String systemName) {
        this.systemName = systemName;
        touch();
    }

    /** null이면 문서 연결을 끊는다. */
    public void changeDocument(Long documentId) {
        this.documentId = documentId;
        touch();
    }

    public void changeNeedsReview(boolean needsReview) {
        this.needsReview = needsReview;
        touch();
    }

    /** 삭제 대신 비활성으로 둔다. 이미 만든 할 일은 그대로 남는다. */
    public void changeActive(boolean active) {
        this.active = active;
        touch();
    }

    private void touch() {
        this.updatedAt = OffsetDateTime.now();
    }
}
