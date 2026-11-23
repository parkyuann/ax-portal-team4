package com.axportal.knowledge;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.axportal.knowledge.NlpKnowledgeClient.ExampleIndexEntry;
import com.axportal.knowledge.NlpKnowledgeClient.IntentIndexEntry;
import com.axportal.knowledge.NlpKnowledgeClient.NlpKnowledgeException;
import java.net.ConnectException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** NLP 예시 준비 호출. 스프링 컨텍스트 없이 가짜 서버로 확인한다. */
class HttpNlpKnowledgeClientTest {

    private static final String URL = "http://nlp.test/internal/ask/prepare";

    private MockRestServiceServer server;
    private HttpNlpKnowledgeClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://nlp.test");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new HttpNlpKnowledgeClient(builder.build(), "/internal/ask/prepare");
    }

    private static ExampleIndexEntry entry(long id, long intentId, String question,
                                           boolean active) {
        return new ExampleIndexEntry(id, intentId, 1L, question, active);
    }

    private static List<ExampleIndexEntry> one() {
        return List.of(entry(10, 3, "출결은 어떻게 하나요", true));
    }

    @Test
    void 활성_예시만_사업과_의도_번호를_문자열로_보낸다() {
        server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.businessId").value("1"))
                .andExpect(jsonPath("$.examples.length()").value(2))
                .andExpect(jsonPath("$.examples[0].intentId").value("3"))
                .andExpect(jsonPath("$.examples[0].question").value("출결은 어떻게 하나요"))
                .andExpect(jsonPath("$.examples[1].intentId").value("4"))
                .andExpect(jsonPath("$.examples[1].question").value("휴가는요"))
                .andRespond(withSuccess("{\"contentVersion\":\"c1\"}",
                        MediaType.APPLICATION_JSON));

        client.prepareExamples(1L, List.of(
                entry(10, 3, "출결은 어떻게 하나요", true),
                entry(11, 3, "내려둔 문장", false),
                entry(12, 4, "휴가는요", true)));

        server.verify();
    }

    @Test
    void 활성_예시가_없으면_빈_배열로_보낸다() {
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.businessId").value("1"))
                .andExpect(jsonPath("$.examples").isEmpty())
                .andRespond(withSuccess("{\"contentVersion\":\"c1\"}",
                        MediaType.APPLICATION_JSON));

        client.prepareExamples(1L, List.of(entry(11, 3, "내려둔 문장", false)));

        server.verify();
    }

    @Test
    void 활성_예시가_5000개까지는_보내고_내려둔_예시는_세지_않는다() {
        List<ExampleIndexEntry> examples = new ArrayList<>(IntStream.rangeClosed(1, 5000)
                .mapToObj(i -> entry(i, 1, "질문 " + i, true))
                .toList());
        examples.add(entry(9999, 1, "내려둔 문장", false));
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.examples.length()").value(5000))
                .andRespond(withSuccess("{\"contentVersion\":\"c1\"}",
                        MediaType.APPLICATION_JSON));

        client.prepareExamples(1L, examples);

        server.verify();
    }

    @Test
    void 활성_예시가_5000개를_넘으면_NLP를_부르지_않고_실패한다() {
        List<ExampleIndexEntry> examples = IntStream.rangeClosed(1, 5001)
                .mapToObj(i -> entry(i, 1, "질문 " + i, true))
                .toList();

        assertThatThrownBy(() -> client.prepareExamples(1L, examples))
                .isInstanceOf(NlpKnowledgeException.class);
        // 기대한 요청이 없으니 불렀다면 가짜 서버가 먼저 실패한다
        server.verify();
    }

    @Test
    void 모르는_키가_있어도_받는다() {
        server.expect(requestTo(URL))
                .andRespond(withSuccess("{\"contentVersion\":\"c1\",\"extra\":1}",
                        MediaType.APPLICATION_JSON));

        assertThatCode(() -> client.prepareExamples(1L, one())).doesNotThrowAnyException();
    }

    @Test
    void 검색을_쓸_수_없다는_503은_NlpKnowledgeException이다() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"detail\":\"SEARCH_UNAVAILABLE\"}"));

        assertThatThrownBy(() -> client.prepareExamples(1L, one()))
                .isInstanceOf(NlpKnowledgeException.class);
    }

    @Test
    void 형식_오류_422는_NlpKnowledgeException이다() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"detail\":\"INVALID_INDEX_REQUEST\"}"));

        assertThatThrownBy(() -> client.prepareExamples(1L, one()))
                .isInstanceOf(NlpKnowledgeException.class);
    }

    @Test
    void 모르는_4xx도_NlpKnowledgeException이다() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> client.prepareExamples(1L, one()))
                .isInstanceOf(NlpKnowledgeException.class);
    }

    @Test
    void 서버_오류는_NlpKnowledgeException이다() {
        server.expect(requestTo(URL)).andRespond(withServerError());

        assertThatThrownBy(() -> client.prepareExamples(1L, one()))
                .isInstanceOf(NlpKnowledgeException.class);
    }

    @Test
    void NLP에_닿지_못하면_NlpKnowledgeException이다() {
        server.expect(requestTo(URL)).andRespond(request -> {
            throw new ConnectException("connection refused");
        });

        assertThatThrownBy(() -> client.prepareExamples(1L, one()))
                .isInstanceOf(NlpKnowledgeException.class);
    }

    @Test
    void 빈_본문이면_NlpKnowledgeException이다() {
        server.expect(requestTo(URL))
                .andRespond(withSuccess().contentType(MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.prepareExamples(1L, one()))
                .isInstanceOf(NlpKnowledgeException.class);
    }

    @Test
    void contentVersion이_없거나_비어_있으면_NlpKnowledgeException이다() {
        server.expect(requestTo(URL))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client.prepareExamples(1L, one()))
                .isInstanceOf(NlpKnowledgeException.class);

        server.reset();
        server.expect(requestTo(URL))
                .andRespond(withSuccess("{\"contentVersion\":\" \"}",
                        MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> client.prepareExamples(1L, one()))
                .isInstanceOf(NlpKnowledgeException.class);
    }

    @Test
    void 본문이_깨진_JSON이면_NlpKnowledgeException이다() {
        server.expect(requestTo(URL))
                .andRespond(withSuccess("{not json", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.prepareExamples(1L, one()))
                .isInstanceOf(NlpKnowledgeException.class);
    }

    @Test
    void 개별_동기화_호출은_NLP를_부르지_않는다() {
        client.syncExample(entry(10, 3, "질문", true));
        client.syncIntent(new IntentIndexEntry(1L, 1L, "INT-1", "이름", "SCREEN", "/tasks", true));

        // 기대한 요청이 없으니 불렀다면 가짜 서버가 먼저 실패한다
        server.verify();
    }
}
