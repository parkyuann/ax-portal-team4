package com.axportal.ask;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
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
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * NLP의 질문 검색(POST /internal/ask/search)을 부르는 실제 구현.
 *
 * app.ask.nlp.enabled=true일 때만 등록되고, 꺼져 있으면 NoResultNlpSearchClient가 쓰인다.
 * 주소, 타임아웃, 서비스 토큰은 색인 연동과 같은 app.nlp.* 설정을 쓴다.
 *
 * 요청에는 허용 문서와 활성 예시를 싣는다. NLP는 이 범위 안에서만 검색한다.
 *
 * 닿지 못한 모든 경우(연결 실패, 타임아웃, 5xx, 모르는 4xx, 깨진 응답)는
 * NlpSearchException이다. 서비스가 503으로 바꾼다. NLP가 개인정보 오류(422
 * PERSONAL_DATA_DETECTED)를 주면 앞단 검사를 빠져나간 질문이므로 같은 422로 돌려준다.
 *
 * 질문 원문과 응답 본문은 로그에 남기지 않는다.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.ask.nlp.enabled", havingValue = "true")
public class HttpNlpSearchClient implements NlpSearchClient {

    private static final String PERSONAL_DATA = "PERSONAL_DATA_DETECTED";

    private final RestClient restClient;
    private final String path;

    @Autowired
    public HttpNlpSearchClient(RestClient.Builder builder,
                               @Value("${app.nlp.base-url}") String baseUrl,
                               @Value("${app.ask.nlp.path:/internal/ask/search}") String path,
                               @Value("${app.nlp.connect-timeout}") Duration connectTimeout,
                               @Value("${app.nlp.read-timeout}") Duration readTimeout,
                               @Value("${app.nlp.token:}") String token) {
        this.restClient = NlpRestClients.create(
                builder, baseUrl, connectTimeout, readTimeout, token);
        this.path = path;
    }

    /** 테스트에서 가짜 서버를 붙인 RestClient를 넣으려는 생성자다. */
    HttpNlpSearchClient(RestClient restClient, String path) {
        this.restClient = restClient;
        this.path = path;
    }

    @Override
    public SearchResult search(SearchRequest request) {
        NlpResponse body;
        try {
            body = restClient.post()
                    .uri(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(toBody(request))
                    .retrieve()
                    .body(NlpResponse.class);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode().value() == 422
                    && e.getResponseBodyAsString().contains(PERSONAL_DATA)) {
                throw new ApiException(ErrorCode.PERSONAL_DATA_DETECTED, List.of(
                        new ApiException.FieldError("question", "PERSONAL_DATA",
                                "개인정보로 보이는 내용을 빼고 다시 입력해 주세요.")));
            }
            log.warn("물어보기 검색이 거절됐다 status={}", e.getStatusCode().value());
            throw new NlpSearchException("NLP가 요청을 거절했다", e);
        } catch (HttpServerErrorException e) {
            log.warn("물어보기 검색이 실패했다 status={}", e.getStatusCode().value());
            throw new NlpSearchException("NLP 서버 오류", e);
        } catch (RestClientException e) {
            // 연결 실패, 타임아웃, 응답 해석 실패
            log.warn("물어보기 검색에 닿지 못했다 {}", e.getClass().getSimpleName());
            throw new NlpSearchException("NLP에 닿지 못했다", e);
        }
        if (body == null) {
            throw new NlpSearchException("NLP 응답이 비어 있다", null);
        }
        return toResult(body);
    }

    private NlpRequest toBody(SearchRequest request) {
        return new NlpRequest(
                String.valueOf(request.businessId()),
                request.question(),
                request.examples().stream()
                        .map(e -> new NlpExample(String.valueOf(e.intentId()), e.question()))
                        .toList(),
                request.allowedDocumentIds().stream().map(String::valueOf).toList());
    }

    private SearchResult toResult(NlpResponse body) {
        try {
            List<IntentHit> intents = body.intents() == null ? List.of()
                    : body.intents().stream()
                      .map(i -> new IntentHit(Long.parseLong(i.intentId().trim()), i.score()))
                      .toList();
            List<PassageHit> passages = body.passages() == null ? List.of()
                    : body.passages().stream()
                      .map(p -> new PassageHit(Long.parseLong(p.documentId().trim()),
                              p.page(), p.excerpt(), p.score(),
                              p.indexVersionId() == null ? null : Long.valueOf(p.indexVersionId()),
                              p.chunkNo()))
                      .toList();
            return new SearchResult(intents, passages, body.modelVersion(), body.contentVersion());
        } catch (NumberFormatException | NullPointerException e) {
            // id가 숫자가 아니거나 필수 값이 빠졌다. 믿을 수 없는 응답이다
            throw new NlpSearchException("NLP 응답 형식이 맞지 않는다", e);
        }
    }

    record NlpRequest(String businessId, String question, List<NlpExample> examples,
                      List<String> allowedDocumentIds) {
    }

    record NlpExample(String intentId, String question) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record NlpResponse(List<NlpIntent> intents, List<NlpPassage> passages,
                       String modelVersion, String contentVersion) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record NlpIntent(String intentId, double score) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record NlpPassage(String documentId, int page, String excerpt, double score,
                      String indexVersionId, Integer chunkNo) {
    }
}
