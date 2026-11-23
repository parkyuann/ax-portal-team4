package com.axportal.alert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** 실제 메신저를 부르지 않고, 형식별로 보내는 본문만 확인한다. */
class WebhookSenderTest {

    private static final String URL = "https://example.test/webhook";

    private MockRestServiceServer server;

    private WebhookSender sender(String url, WebhookSender.Format format) {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        return new WebhookSender(builder, url, format);
    }

    @Test
    void 디스코드는_content로_보내고_멘션을_막는다() {
        WebhookSender sender = sender(URL, WebhookSender.Format.DISCORD);
        // 할 일 제목에 @everyone이 들어 있어도 채널 전체 알림이 울리면 안 된다
        server.expect(requestTo(URL)).andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {"content":"@everyone 업무 1","allowed_mentions":{"parse":[]}}
                        """, JsonCompareMode.STRICT))
                .andRespond(withSuccess());

        sender.send("@everyone 업무 1");

        server.verify();
    }

    @Test
    void 슬랙은_text로_보내고_제어_문자를_이스케이프한다() {
        WebhookSender sender = sender(URL, WebhookSender.Format.SLACK);
        // 슬랙은 <!channel> 같은 표기를 명령으로 읽는다. 사용자가 쓴 글자로만 보이게 바꾼다
        server.expect(requestTo(URL))
                .andExpect(content().json("""
                        {"text":"&lt;!channel&gt; A &amp; B"}
                        """, JsonCompareMode.STRICT))
                .andRespond(withSuccess());

        sender.send("<!channel> A & B");

        server.verify();
    }

    @Test
    void 메신저가_오류로_답하면_예외를_던진다() {
        WebhookSender sender = sender(URL, WebhookSender.Format.DISCORD);
        server.expect(requestTo(URL)).andRespond(withServerError());

        assertThatThrownBy(() -> sender.send("업무 1")).isInstanceOf(RestClientException.class);
    }

    @Test
    void 너무_많이_보내_429를_받으면_기다렸다가_한_번_다시_보낸다() {
        WebhookSender sender = sender(URL, WebhookSender.Format.DISCORD);
        server.expect(ExpectedCount.once(), requestTo(URL))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", "0"));
        server.expect(ExpectedCount.once(), requestTo(URL)).andRespond(withSuccess());

        sender.send("업무 1");

        server.verify();
    }

    @Test
    void 다시_보내도_429면_예외를_던진다() {
        WebhookSender sender = sender(URL, WebhookSender.Format.DISCORD);
        server.expect(ExpectedCount.twice(), requestTo(URL))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", "0"));

        assertThatThrownBy(() -> sender.send("업무 1")).isInstanceOf(RestClientException.class);
        server.verify();
    }

    @Test
    void 주소가_비어_있으면_설정되지_않은_것이다() {
        assertThat(sender("  ", WebhookSender.Format.DISCORD).isConfigured()).isFalse();
        assertThat(sender(URL, WebhookSender.Format.DISCORD).isConfigured()).isTrue();
    }
}
