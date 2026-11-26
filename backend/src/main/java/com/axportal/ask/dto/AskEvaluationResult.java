package com.axportal.ask.dto;

import com.axportal.ask.AskResultType;
import java.util.List;

/** F21 평가용 읽기 응답. 질문 원문이나 실제 사용자 로그 ID를 반환하지 않는다. */
public record AskEvaluationResult(boolean privacyWarning, List<RankedIntent> rankedIntents,
                                  Double bestPassageScore, Thresholds thresholds) {

    public record RankedIntent(String intentKey, double score, AskResultType resultType) {
    }

    public record Thresholds(boolean directAnswersEnabled, double answerThreshold,
                             double candidateThreshold, double passageThreshold) {
    }
}
