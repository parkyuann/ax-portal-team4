package com.axportal.document.index;

import com.axportal.document.index.dto.IndexAccepted;
import com.axportal.document.index.dto.IndexRequest;
import com.axportal.document.index.dto.JobStatus;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * NLP 색인 서비스 호출.
 *
 * 통신은 포털 → NLP 단방향이다. NLP가 포털을 호출하지 않으므로
 * 수신 엔드포인트와 내부 인증이 필요하지 않다.
 *
 * "작업을 찾을 수 없다"와 "NLP에 닿지 못했다"를 반드시 구분한다.
 * 전자는 빈 값으로, 후자는 예외로 알린다. 둘을 섞으면 호출한 쪽이
 * 폴링을 멈춰야 할지 계속해야 할지 판단할 수 없다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NlpIndexClient {

    private final RestClient nlpRestClient;

    /** 색인 요청. 응답의 jobId를 documents.index_job_id에 저장한다. */
    public IndexAccepted requestIndex(IndexRequest request) {
        try {
            return nlpRestClient.post()
                    .uri("/index")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(IndexAccepted.class);
        } catch (RestClientException e) {
            log.warn("색인 요청 실패 documentId={} fileVersion={}",
                    request.documentId(), request.fileVersion(), e);
            throw new NlpUnavailableException(e);
        }
    }

    /**
     * 작업 상태 조회.
     *
     * 빈 값은 NLP가 그 작업을 모른다는 뜻이다. NLP가 재시작해 기록을 잃은 경우가 여기다.
     * 연결 실패·타임아웃·5xx는 작업의 존재 여부를 말해주지 않으므로 예외로 올린다.
     */
    public Optional<JobStatus> getJobStatus(String jobId) {
        try {
            return Optional.ofNullable(
                    nlpRestClient.get()
                            .uri("/jobs/{jobId}", jobId)
                            .retrieve()
                            .body(JobStatus.class));
        } catch (HttpClientErrorException.NotFound e) {
            // NLP가 모르는 작업이다. 다시 물어도 결과가 같으므로 폴링을 멈춰야 한다
            return Optional.empty();
        } catch (RestClientException e) {
            // NotFound도 RestClientException의 자식이라 위에서 먼저 걸러야 한다
            log.warn("작업 상태 조회 실패 jobId={}", jobId, e);
            throw new NlpUnavailableException(e);
        }
    }
}