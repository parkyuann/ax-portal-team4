ALTER TABLE question_logs ADD COLUMN no_answer_kind varchar(30);

-- 이전 답 없음 중 초기 결과로 유형을 판별할 수 있는 행만 분류한다.
UPDATE question_logs
SET no_answer_kind = CASE
    WHEN selected_intent_id IS NOT NULL OR result_type IN ('QA_ANSWER', 'DOCUMENT_EXCERPT', 'SCREEN_LINK')
        THEN 'ANSWER_NOT_HELPFUL'
    WHEN result_type = 'CANDIDATES' THEN 'NO_SUITABLE_CANDIDATE'
END
WHERE no_answer;

ALTER TABLE question_logs ADD CONSTRAINT ck_question_logs_feedback_kind
    CHECK (no_answer_kind IS NULL OR (
        no_answer AND no_answer_kind IN ('NO_SUITABLE_CANDIDATE', 'ANSWER_NOT_HELPFUL', 'PRIVACY_REDACTED')
    ));
