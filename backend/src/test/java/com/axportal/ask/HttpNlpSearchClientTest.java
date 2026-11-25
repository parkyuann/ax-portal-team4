package com.axportal.ask;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.axportal.ask.NlpSearchClient.NlpSearchException;
import com.axportal.ask.NlpSearchClient.SearchRequest;
import com.axportal.ask.NlpSearchClient.SearchResult;
import com.axportal.common.error.ApiException;
import com.axportal.common.nlp.NlpRestClients;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** NLP HTTP 호출. 스프링 컨텍스트 없이 가짜 서버로 확인한다. */
class HttpNlpSearchClientTest {

    private static final String URL = "http://nlp.test/internal/ask/search";

    private MockRestServiceServer server;
    private HttpNlpSearchClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://nlp.test");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new HttpNlpSearchClient(builder.build(), "/internal/ask/search");
    }

    private static SearchRequest request(List<Long> documents, List<ExampleRef> examples) {
        return new SearchRequest(1L, "질문", documents, examples);
    }

    @Test
    void 사업과_질문과_예시와_허용_문서를_문자열_번호로_보내고_응답을_옮긴다() {
        server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.businessId").value("1"))
                .andExpect(jsonPath("$.question").value("출결 기준이 뭐예요"))
                .andExpect(jsonPath("$.examples[0].intentId").value("3"))
                .andExpect(jsonPath("$.examples[0].question").value("출결은 어떻게 하나요"))
                .andExpect(jsonPath("$.examples[1].intentId").value("4"))
                .andExpect(jsonPath("$.allowedDocumentIds[0]").value("12"))
                .andExpect(jsonPath("$.allowedDocumentIds[1]").value("15"))
                .andRespond(withSuccess("""
                        {"intents":[{"intentId":"3","score":0.82}],
                         "passages":[{"documentId":"12","indexVersionId":"41","page":3,
                                      "chunkNo":2,"excerpt":"원문","score":0.71}],
                         "modelVersion":"e5","contentVersion":"c1"}
                        """, MediaType.APPLICATION_JSON));

        SearchResult result = client.search(new SearchRequest(1L, "출결 기준이 뭐예요", List.of(12L, 15L),
                List.of(new ExampleRef(31L, 3L, "출결은 어떻게 하나요"), new ExampleRef(41L, 4L, "휴가는요"))));

        assertThat(result.intents()).hasSize(1);
        assertThat(result.intents().get(0).intentId()).isEqualTo(3L);
        assertThat(result.intents().get(0).score()).isEqualTo(0.82);
        assertThat(result.passages().get(0).documentId()).isEqualTo(12L);
        assertThat(result.passages().get(0).page()).isEqualTo(3);
        assertThat(result.passages().get(0).indexVersionId()).isEqualTo(41L);
        assertThat(result.passages().get(0).chunkNo()).isEqualTo(2);
        assertThat(result.passages().get(0).excerpt()).isEqualTo("원문");
        assertThat(result.modelVersion()).isEqualTo("e5");
        assertThat(result.contentVersion()).isEqualTo("c1");
        server.verify();
    }

    @Test
    void 허용_문서가_없으면_빈_배열로_보낸다() {
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.allowedDocumentIds").isEmpty())
                .andRespond(withSuccess("""
                        {"intents":[],"passages":[],"modelVersion":null,"contentVersion":null}
                        """, MediaType.APPLICATION_JSON));

        SearchResult result = client.search(request(List.of(), List.of()));

        assertThat(result.intents()).isEmpty();
        assertThat(result.passages()).isEmpty();
    }

    @Test
    void 키가_빠졌거나_모르는_키가_있어도_받는다() {
        server.expect(requestTo(URL))
                .andRespond(withSuccess("""
                        {"intents":[{"intentId":"3","score":0.5,"extra":"x"}],"unknown":1}
                        """, MediaType.APPLICATION_JSON));

        SearchResult result = client.search(request(List.of(1L), List.of()));

        assertThat(result.intents()).hasSize(1);
        assertThat(result.passages()).isEmpty();
        assertThat(result.modelVersion()).isNull();
    }

    @Test
    void 서버_오류는_NlpSearchException이다() {
        server.expect(requestTo(URL)).andRespond(withServerError());

        assertThatThrownBy(() -> client.search(request(List.of(1L), List.of())))
                .isInstanceOf(NlpSearchException.class);
    }

    @Test
    void 모르는_4xx도_NlpSearchException이다() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.FORBIDDEN)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"detail\":\"ACCESS_DENIED\"}"));

        assertThatThrownBy(() -> client.search(request(List.of(1L), List.of())))
                .isInstanceOf(NlpSearchException.class);
    }

    @Test
    void 개인정보_422는_같은_422로_돌려준다() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"detail\":\"PERSONAL_DATA_DETECTED\"}"));

        assertThatThrownBy(() -> client.search(request(List.of(1L), List.of())))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void 형식_오류_422는_NlpSearchException이다() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"detail\":\"INVALID_REQUEST\"}"));

        assertThatThrownBy(() -> client.search(request(List.of(1L), List.of())))
                .isInstanceOf(NlpSearchException.class);
    }

    @Test
    void 번호가_숫자가_아니면_NlpSearchException이다() {
        server.expect(requestTo(URL))
                .andRespond(withSuccess("""
                        {"intents":[{"intentId":"abc","score":0.9}],"passages":[]}
                        """, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.search(request(List.of(1L), List.of())))
                .isInstanceOf(NlpSearchException.class);
    }

    @Test
    void 본문이_깨진_JSON이면_NlpSearchException이다() {
        server.expect(requestTo(URL))
                .andRespond(withSuccess("{not json", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.search(request(List.of(1L), List.of())))
                .isInstanceOf(NlpSearchException.class);
    }

    @Test
    void 빈_본문이면_NlpSearchException이다() {
        server.expect(requestTo(URL))
                .andRespond(withSuccess().contentType(MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.search(request(List.of(1L), List.of())))
                .isInstanceOf(NlpSearchException.class);
    }

    @Test
    void 서비스_토큰이_있으면_Bearer로_보낸다() {
        RestClient.Builder builder = NlpRestClients.withToken(
                RestClient.builder().baseUrl("http://nlp.test"), " secret ");
        MockRestServiceServer tokenServer = MockRestServiceServer.bindTo(builder).build();
        HttpNlpSearchClient tokenClient =
                new HttpNlpSearchClient(builder.build(), "/internal/ask/search");
        tokenServer.expect(requestTo(URL))
                .andExpect(header("Authorization", "Bearer secret"))
                .andRespond(withSuccess("{\"intents\":[],\"passages\":[]}",
                        MediaType.APPLICATION_JSON));

        tokenClient.search(request(List.of(1L), List.of()));

        tokenServer.verify();
    }

    @Test
    void 토큰이_비어_있으면_인증_헤더를_붙이지_않는다() {
        RestClient.Builder builder = NlpRestClients.withToken(
                RestClient.builder().baseUrl("http://nlp.test"), "");
        MockRestServiceServer tokenServer = MockRestServiceServer.bindTo(builder).build();
        HttpNlpSearchClient tokenClient =
                new HttpNlpSearchClient(builder.build(), "/internal/ask/search");
        tokenServer.expect(requestTo(URL))
                .andExpect(headerDoesNotExist("Authorization"))
                .andRespond(withSuccess("{\"intents\":[],\"passages\":[]}",
                        MediaType.APPLICATION_JSON));

        tokenClient.search(request(List.of(1L), List.of()));

        tokenServer.verify();
    }
}
