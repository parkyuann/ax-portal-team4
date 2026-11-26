package com.axportal.ask.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 확신이 낮을 때 사용자에게 보인 후보. 질문마다 최대 3개다.
 *
 * 사용자가 고를 수 있는 것은 여기 저장된 후보뿐이다(명세 ASK02). score는 검색 점수이며
 * 정답 확률이 아니다. 기본키가 (question_log_id, rank_no)라 IdClass로 매핑한다.
 */
@Entity
@Table(name = "question_log_candidates")
@IdClass(QuestionLogCandidate.Key.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class QuestionLogCandidate {

    @Id
    @Column(name = "question_log_id")
    private Long questionLogId;

    @Id
    @Column(name = "rank_no")
    private int rankNo;

    @Column(name = "intent_id", nullable = false)
    private Long intentId;

    @Column(nullable = false, precision = 5, scale = 4)
    private BigDecimal score;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "passage_references", nullable = false, columnDefinition = "jsonb")
    private List<PassageReference> passageReferences;

    public record PassageReference(long documentId, long indexVersionId, int page, int chunkNo) {
    }

    public static QuestionLogCandidate create(Long questionLogId, int rankNo,
                                              Long intentId, BigDecimal score,
                                              List<PassageReference> passageReferences) {
        QuestionLogCandidate candidate = new QuestionLogCandidate();
        candidate.questionLogId = questionLogId;
        candidate.rankNo = rankNo;
        candidate.intentId = intentId;
        candidate.score = score;
        candidate.passageReferences = List.copyOf(passageReferences);
        return candidate;
    }

    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private Long questionLogId;
        private int rankNo;
    }
}
