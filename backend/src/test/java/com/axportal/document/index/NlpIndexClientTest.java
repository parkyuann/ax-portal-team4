package com.axportal.document.index;

import com.axportal.document.index.dto.JobStatus;
import java.io.IOException;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * 클라이언트가 NLP 응답을 어떻게 나누는지 본다.
 *
 * 이 구분이 이번 변경의 핵심이다. 컨트롤러 테스트는 클라이언트를 가짜로 바꾸므로
 * 여기 로직을 거치지 않는다. 그래서 NLP 쪽을 흉내 내 직접 확인한다.
 *
 * "작업이 없다"와 "NLP에 닿지 못했다"가 섞이면 스케줄러가 폴링을 멈춰야 할지
 * 계속해야 할지 판단할 수 없다.
 */
class NlpIndexClientTest {

    private static final String BASE_URL = "http://nlp.example";

    private MockRestServiceServer nlpServer;
    private NlpIndexClient nlpIndexClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        nlpServer = MockRestServiceServer.bindTo(builder).build();
        nlpIndexClient = new NlpIndexClient(builder.build());
    }

    @Test
    @DisplayName("작업이 있으면 상태를 담아 돌려준다")
    void 작업이_있으면_상태를_돌려준다() {
        nlpServer.expect(requestTo(BASE_URL + "/jobs/job-1"))
                .andRespond(withSuccess("""
                        {"status":"READY","indexVersionId":"iv-1","chunkCount":12}""",
                        MediaType.APPLICATION_JSON));

        Optional<JobStatus> found = nlpIndexClient.getJobStatus("job-1");

        assertThat(found).isPresent();
        assertThat(found.get().status()).isEqualTo("READY");
        assertThat(found.get().indexVersionId()).isEqualTo("iv-1");
        nlpServer.verify();
    }

    @Test
    @DisplayName("NLP가 404를 주면 빈 값이다")
    void 없는_작업은_빈_값이다() {
        // NLP가 정상 응답했고 그런 작업이 없다고 말한 경우다.
        // 다시 물어도 결과가 같으므로 호출한 쪽은 폴링을 멈춰야 한다
        nlpServer.expect(requestTo(BASE_URL + "/jobs/job-none"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(nlpIndexClient.getJobStatus("job-none")).isEmpty();
        nlpServer.verify();
    }

    @Test
    @DisplayName("NLP에 닿지 못하면 예외다. 빈 값으로 삼키지 않는다")
    void 통신_실패는_예외다() {
        // 작업이 있는지 없는지 모르는 상태다. 빈 값으로 돌려주면
        // 호출한 쪽이 "작업 없음"으로 읽고 폴링을 멈춘다
        nlpServer.expect(requestTo(BASE_URL + "/jobs/job-1"))
                .andRespond(request -> {
                    throw new IOException("연결 거부");
                });

        assertThatThrownBy(() -> nlpIndexClient.getJobStatus("job-1"))
                .isInstanceOf(NlpUnavailableException.class);
        nlpServer.verify();
    }

    @Test
    @DisplayName("NLP가 5xx를 주면 예외다")
    void 서버_오류는_예외다() {
        nlpServer.expect(requestTo(BASE_URL + "/jobs/job-1"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThatThrownBy(() -> nlpIndexClient.getJobStatus("job-1"))
                .isInstanceOf(NlpUnavailableException.class);
        nlpServer.verify();
    }
}