package com.axportal.knowledge.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
 * 의도의 예시 질문. 사용자의 질문이 어느 의도인지 가르는 기준 문장이다(명세 12절).
 *
 * 삭제 대신 active=false로 내린다. 명세 NLP06이 물리 삭제 대신 비활성화를 정했다.
 * 같은 의도 안에서 같은 문장은 하나뿐이다. V1의 유일 제약이 대소문자를 구분하므로
 * 중복 판정도 같은 기준이다.
 */
@Entity
@Table(name = "intent_examples")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IntentExample {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "intent_id", nullable = false, updatable = false)
    private Long intentId;

    @Column(nullable = false, length = 1000)
    private String question;

    @Column(nullable = false)
    private boolean active;

    @Version
    @Column(nullable = false)
    private int version = 1;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public static IntentExample create(Long intentId, String question) {
        IntentExample example = new IntentExample();
        example.intentId = intentId;
        example.question = question;
        example.active = true;
        OffsetDateTime now = OffsetDateTime.now();
        example.createdAt = now;
        example.updatedAt = now;
        return example;
    }

    public void changeQuestion(String question) {
        this.question = question;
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