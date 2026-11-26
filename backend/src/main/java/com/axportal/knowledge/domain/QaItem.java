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
 * 지식 답변(Q&A). 질문 하나에 정해 둔 답변이 붙는다(명세 12절).
 *
 * 삭제 대신 active=false로 내린다. 의도가 target_qa_id로 이 행을 참조하므로 지우면
 * 연결이 끊긴다.
 *
 * DB 컬럼 qa_key와 page_no는 API에서 key와 page로 나간다.
 */
@Entity
@Table(name = "qa_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class QaItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "business_id", nullable = false, updatable = false)
    private Long businessId;

    @Column(name = "qa_key", nullable = false, updatable = false, length = 100)
    private String qaKey;

    @Column(nullable = false, length = 1000)
    private String question;

    @Column(nullable = false, columnDefinition = "text")
    private String answer;

    @Column(name = "document_id")
    private Long documentId;

    @Column(name = "page_no")
    private Integer pageNo;

    @Column(nullable = false)
    private boolean active;

    @Version
    @Column(nullable = false)
    private int version = 1;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public static QaItem create(Long businessId, String qaKey, String question, String answer,
                                Long documentId, Integer pageNo, boolean active) {
        QaItem item = new QaItem();
        item.businessId = businessId;
        item.qaKey = qaKey;
        item.question = question;
        item.answer = answer;
        item.documentId = documentId;
        item.pageNo = pageNo;
        item.active = active;
        OffsetDateTime now = OffsetDateTime.now();
        item.createdAt = now;
        item.updatedAt = now;
        return item;
    }

    public void changeQuestion(String question) {
        this.question = question;
        touch();
    }

    public void changeAnswer(String answer) {
        this.answer = answer;
        touch();
    }

    /** 문서와 쪽은 한 덩어리다. 문서를 바꾸거나 떼면 쪽도 같이 정한다. */
    public void changeSource(Long documentId, Integer pageNo) {
        this.documentId = documentId;
        this.pageNo = pageNo;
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
