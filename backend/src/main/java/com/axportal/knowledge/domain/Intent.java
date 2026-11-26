package com.axportal.knowledge.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 질문의 의도. 이 의도로 분류된 질문이 어디로 이어지는지를 정한다(명세 12절).
 *
 * 대상은 종류에 맞는 컬럼 하나만 채우고 나머지는 null이다. V1의 ck_intents_target_pair가
 * 이를 강제하므로, 대상을 바꿀 때는 세 컬럼을 한 번에 정한다.
 *
 * 삭제 대신 active=false로 내린다. 예시 질문이 intent_id로 이 행을 참조한다.
 */
@Entity
@Table(name = "intents")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Intent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "business_id", nullable = false, updatable = false)
    private Long businessId;

    @Column(name = "intent_key", nullable = false, updatable = false, length = 100)
    private String intentKey;

    @Column(nullable = false, length = 200)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false, length = 10)
    private IntentTargetType targetType;

    @Column(name = "target_qa_id")
    private Long targetQaId;

    @Column(name = "target_document_id")
    private Long targetDocumentId;

    @Column(name = "target_screen_path", length = 500)
    private String targetScreenPath;

    @Column(nullable = false)
    private boolean active;

    @Version
    @Column(nullable = false)
    private int version = 1;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public static Intent create(Long businessId, String intentKey, String name,
                                IntentTargetType targetType, Long targetQaId,
                                Long targetDocumentId, String targetScreenPath,
                                boolean active) {
        Intent intent = new Intent();
        intent.businessId = businessId;
        intent.intentKey = intentKey;
        intent.name = name;
        intent.targetType = targetType;
        intent.targetQaId = targetQaId;
        intent.targetDocumentId = targetDocumentId;
        intent.targetScreenPath = targetScreenPath;
        intent.active = active;
        OffsetDateTime now = OffsetDateTime.now();
        intent.createdAt = now;
        intent.updatedAt = now;
        return intent;
    }

    public void rename(String name) {
        this.name = name;
        touch();
    }

    /** 종류와 세 대상 컬럼을 한 번에 정한다. 종류에 맞지 않는 컬럼은 호출한 쪽이 null로 준다. */
    public void changeTarget(IntentTargetType targetType, Long targetQaId,
                             Long targetDocumentId, String targetScreenPath) {
        this.targetType = targetType;
        this.targetQaId = targetQaId;
        this.targetDocumentId = targetDocumentId;
        this.targetScreenPath = targetScreenPath;
        touch();
    }

    public void changeActive(boolean active) {
        this.active = active;
        touch();
    }

    private void touch() {
        this.updatedAt = OffsetDateTime.now();
    }
}