-- Keep the coordinates of passages found for a candidate. The current
-- authorized text is read from document_chunks when the candidate is selected.
ALTER TABLE question_log_candidates
    ADD COLUMN passage_references jsonb NOT NULL DEFAULT '[]'::jsonb;
