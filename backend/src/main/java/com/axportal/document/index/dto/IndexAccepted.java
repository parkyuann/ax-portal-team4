package com.axportal.document.index.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 색인 요청 접수 응답. jobId를 documents.index_job_id에 저장한다.
 *
 * ignoreUnknown은 JobStatus와 같은 이유다. NLP가 주는 응답이라
 * 필드가 늘어도 깨지지 않아야 한다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record IndexAccepted(String jobId) {
}