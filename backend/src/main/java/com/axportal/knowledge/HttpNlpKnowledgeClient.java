package com.axportal.knowledge;

import com.axportal.common.nlp.NlpRestClients;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Duration;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * NLP의 예시 준비(POST /internal/ask/prepare)를 부르는 실제 구현.
 *
 * app.ask.nlp.enabled=true일 때만 등록되고, 꺼져 있으면 SkippingNlpKnowledgeClient가 쓰인다.
 * 주소, 타임아웃, 서비스 토큰은 검색·색인 연동과 같은 app.nlp.* 설정을 쓴다.
 *
 * NLP는 의도·Q&A 본문을 받지 않고 예시 문장과 의도 번호만 받는다. 그래서 syncQa,
 * syncIntent, syncExample은 NLP를 부르지 않는다. 예시 변경은 prepareExamples로
 * 그 사업의 활성 예시 전체를 보내서 반영한다.
 *
 * 닿지 못했거나 NLP가 거부한 모든 경우(연결 실패, 타임아웃, 4xx, 5xx, 깨진 응답)는
 * NlpKnowledgeException이다. 호출한 쪽이 저장을 되돌리고 503 INDEX_UPDATE_FAILED로 바꾼다.
 *
 * 예시 문장은 로그에 남기지 않는다.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.ask.nlp.enabled", havingValue = "true")
public class HttpNlpKnowledgeClient implements NlpKnowledgeClient {

    /** NLP가 한 번에 받는 예시의 최대 개수. */
    static final int MAX_EXAMPLES = 5000;

    private final RestClient restClient;
    private final String preparePath;

    @Autowired
    public HttpNlpKnowledgeClient(RestClient.Builder builder,
                                  @Value("${app.nlp.base-url}") String baseUrl,
                                  @Value("${app.ask.nlp.prepare-path:/internal/ask/prepare}")
                                  String preparePath,
                                  @Value("${app.nlp.connect-timeout}") Duration connectTimeout,
                                  @Value("${app.nlp.read-timeout}") Duration readTimeout,
                                  @Value("${app.nlp.token:}") String token) {
        this.restClient = NlpRestClients.create(
                builder, baseUrl, connectTimeout, readTimeout, token);
        this.preparePath = preparePath;
    }

    /** 테스트에서 가짜 서버를 붙인 RestClient를 넣으려는 생성자다. */
    HttpNlpKnowledgeClient(RestClient restClient, String preparePath) {
        this.restClient = restClient;
        this.preparePath = preparePath;
    }

    @Override
    public void syncQa(QaIndexEntry entry) {
        // NLP는 Q&A를 읽지 않고 Spring이 DB로 해석한다. 보낼 것이 없다
        log.debug("Q&A는 NLP로 보내지 않는다 id={}", entry.id());
    }

    @Override
    public void syncIntent(IntentIndexEntry entry) {
        // NLP는 의도 이름·대상을 읽지 않는다. 의도를 끄는 경우는 예시 목록에서 빠져서 반영된다
        log.debug("의도는 NLP로 보내지 않는다 id={}", entry.id());
    }

    @Override
    public void syncExample(ExampleIndexEntry entry) {
        // 예시는 한 건이 아니라 사업의 활성 예시 전체로 보낸다. prepareExamples를 쓴다
        log.debug("예시 한 건은 보내지 않는다. prepareExamples로 전체를 보낸다 id={}", entry.id());
    }

    @Override
    public void prepareExamples(Long businessId, List<ExampleIndexEntry> examples) {
        List<PrepareExample> active = examples.stream()
                .filter(ExampleIndexEntry::active)
                .map(e -> new PrepareExample(String.valueOf(e.intentId()), e.question()))
                .toList();
        if (active.size() > MAX_EXAMPLES) {
            throw new NlpKnowledgeException(
                    "활성 예시가 NLP 한도(" + MAX_EXAMPLES + "개)를 넘는다 count=" + active.size(),
                    null);
        }

        PrepareResponse body;
        try {
            body = restClient.post()
                    .uri(preparePath)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new PrepareRequest(String.valueOf(businessId), active))
                    .retrieve()
                    .body(PrepareResponse.class);
        } catch (RestClientResponseException e) {
            // 4xx(형식 오류 422, 인증 401)와 5xx(준비 실패 503)
            int status = e.getStatusCode().value();
            log.warn("예시 준비가 거절되거나 실패했다 businessId={} status={}", businessId, status);
            throw new NlpKnowledgeException("NLP 예시 준비 실패 status=" + status, e);
        } catch (RestClientException e) {
            // 연결 실패, 타임아웃, 응답 해석 실패
            log.warn("예시 준비에 닿지 못했다 businessId={} {}",
                    businessId, e.getClass().getSimpleName());
            throw new NlpKnowledgeException("NLP에 닿지 못했다", e);
        }
        if (body == null || body.contentVersion() == null || body.contentVersion().isBlank()) {
            throw new NlpKnowledgeException("NLP 예시 준비 응답이 비어 있다", null);
        }
        log.info("예시 준비 완료 businessId={} count={}", businessId, active.size());
    }

    record PrepareRequest(String businessId, List<PrepareExample> examples) {
    }

    record PrepareExample(String intentId, String question) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PrepareResponse(String contentVersion) {
    }
}
