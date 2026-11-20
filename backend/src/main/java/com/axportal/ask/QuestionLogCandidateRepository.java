package com.axportal.ask;

import com.axportal.ask.domain.QuestionLogCandidate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface QuestionLogCandidateRepository
        extends JpaRepository<QuestionLogCandidate, QuestionLogCandidate.Key> {

    List<QuestionLogCandidate> findByQuestionLogIdOrderByRankNoAsc(Long questionLogId);
}