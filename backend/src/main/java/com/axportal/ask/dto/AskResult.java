package com.axportal.ask.dto;

import com.axportal.ask.AskResultType;
import java.util.List;

/**
 * 명세 15절 AskResult. 항상 모든 키가 있고 해당 없음은 null이나 빈 배열이다.
 *
 * 문서 결과는 answer 없이 citations만 준다. 생성형 답변은 없다.
 */
public record AskResult(
        String logId,
        AskResultType resultType,
        double confidence,
        String intentId,
        Answer answer,
        List<Candidate> candidates,
        List<Citation> citations,
        String screenPath) {

    public record Answer(String qaId, String text) {
    }

    public record Candidate(String intentId, String name, double score) {
    }

    public record Citation(String documentId, String title, int page, String excerpt,
                           Integer fileVersion) {
    }
}
