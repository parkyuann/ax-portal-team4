package com.axportal.ask;

import com.axportal.ask.domain.QuestionLog;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

interface QuestionStatisticsRepository extends Repository<QuestionLog, Long> {

    String PERIOD = """
            WHERE q.business_id = :businessId
              AND q.created_at >= COALESCE(CAST(:from AS timestamptz), CAST('-infinity' AS timestamptz))
              AND q.created_at < COALESCE(CAST(:to AS timestamptz), CAST('infinity' AS timestamptz))
            """;

    @Query(value = """
            SELECT count(*) AS "questions",
                   count(*) FILTER (WHERE q.no_answer OR q.result_type = 'NO_EVIDENCE') AS "unanswered",
                   count(*) FILTER (WHERE q.result_type = 'CANDIDATES') AS "candidatesShown",
                   count(*) FILTER (WHERE q.result_type = 'CANDIDATES' AND q.selected_intent_id IS NOT NULL)
                       AS "candidatesSelected"
              FROM question_logs q
            """ + PERIOD, nativeQuery = true)
    Counts counts(@Param("businessId") long businessId, @Param("from") OffsetDateTime from,
                  @Param("to") OffsetDateTime to);

    @Query(value = """
            SELECT i.id AS "intentId", i.name AS "name", count(*) AS "questions"
              FROM question_logs q
              JOIN intents i ON i.id = COALESCE(q.selected_intent_id, q.intent_id)
                            AND i.business_id = q.business_id
            """ + PERIOD + """
            GROUP BY i.id, i.name
            ORDER BY count(*) DESC, i.id ASC
            LIMIT 10
            """, nativeQuery = true)
    List<IntentCount> frequentIntents(@Param("businessId") long businessId,
                                     @Param("from") OffsetDateTime from,
                                     @Param("to") OffsetDateTime to);

    @Query(value = """
            SELECT min(trim(q.question)) AS "question", count(*) AS "questions"
              FROM question_logs q
            """ + PERIOD + """
              AND (q.no_answer OR q.result_type = 'NO_EVIDENCE')
            GROUP BY lower(trim(q.question))
            ORDER BY count(*) DESC, min(trim(q.question)) ASC
            LIMIT 10
            """, nativeQuery = true)
    List<UnansweredCount> frequentUnanswered(@Param("businessId") long businessId,
                                            @Param("from") OffsetDateTime from,
                                            @Param("to") OffsetDateTime to);

    interface Counts {
        long getQuestions();
        long getUnanswered();
        long getCandidatesShown();
        long getCandidatesSelected();
    }

    interface IntentCount {
        long getIntentId();
        String getName();
        long getQuestions();
    }

    interface UnansweredCount {
        String getQuestion();
        long getQuestions();
    }
}
