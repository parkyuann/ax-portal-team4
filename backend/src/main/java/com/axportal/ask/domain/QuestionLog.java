package com.axportal.ask.domain;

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
 * 물어보기 질문 기록. 한 번 물을 때마다 하나 생긴다(명세 15절 QuestionLog).
 *
 * 개인정보가 걸린 질문은 가린 문장만 기록한다. resultType은 DB 값(QA_ANSWER 등)으로
 * 저장하고 API 값과의 변환은 AskResultType이 맡는다.
 *
 * 사용자가 후보를 고르면 selectedIntentId가, "원하는 답이 없다"고 하면 noAnswer가
 * 채워진다. 선택 이후 신고 시에는 두 값이 함께 남는다. 처리 상태(status, resolution, linkedIntentId)는
 * 관리자 처리 화면의 몫이라 여기서는 건드리지 않는다.
 */
@Entity
@Table(name = "question_logs")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class QuestionLog {
    public enum FeedbackKind { NO_SUITABLE_CANDIDATE, ANSWER_NOT_HELPFUL, PRIVACY_REDACTED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "business_id", nullable = false, updatable = false)
    private Long businessId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(nullable = false, updatable = false, length = 1000)
    private String question;

    @Column(name = "result_type", nullable = false, length = 30)
    private String resultType;

    @Column(name = "intent_id")
    private Long intentId;

    @Column(name = "no_answer", nullable = false)
    private boolean noAnswer;

    @Enumerated(EnumType.STRING)
    @Column(name = "no_answer_kind", length = 30)
    private FeedbackKind feedbackKind;

    @Column(name = "selected_intent_id")
    private Long selectedIntentId;

    @Column(nullable = false, length = 10)
    private String status;

    @Column(columnDefinition = "text")
    private String resolution;

    @Column(name = "linked_intent_id")
    private Long linkedIntentId;

    @Column(name = "model_version", length = 100)
    private String modelVersion;

    @Column(name = "content_version", length = 100)
    private String contentVersion;

    @Version
    @Column(nullable = false)
    private int version = 1;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public static QuestionLog create(Long businessId, Long userId, String question,
                                     String resultType, Long intentId,
                                     String modelVersion, String contentVersion) {
        QuestionLog log = new QuestionLog();
        log.businessId = businessId;
        log.userId = userId;
        log.question = question;
        log.resultType = resultType;
        log.intentId = intentId;
        log.noAnswer = false;
        log.status = "OPEN";
        log.modelVersion = modelVersion;
        log.contentVersion = contentVersion;
        OffsetDateTime now = OffsetDateTime.now();
        log.createdAt = now;
        log.updatedAt = now;
        return log;
    }

    public void select(Long intentId) {
        this.selectedIntentId = intentId;
        touch();
    }

    public void markNoAnswer(FeedbackKind kind) {
        this.noAnswer = true;
        this.feedbackKind = kind;
        touch();
    }

    /** NLP11 관리자 처리. 처리 상태를 바꾼다. */
    public void changeStatus(String status) {
        this.status = status;
        touch();
    }

    public void changeResolution(String resolution) {
        this.resolution = resolution;
        touch();
    }

    public void linkIntent(Long linkedIntentId) {
        this.linkedIntentId = linkedIntentId;
        touch();
    }

    private void touch() {
        this.updatedAt = OffsetDateTime.now();
    }
}
