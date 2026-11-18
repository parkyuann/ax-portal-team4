package com.axportal.alert;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/**
 * 메신저 채널 웹훅으로 글 하나를 보낸다.
 *
 * 시연은 Discord, 운영은 Slack이다. 둘 다 "JSON 한 덩이를 POST"라 본문 키만 다르므로
 * 인터페이스로 나누지 않고 형식 설정값 하나로 가른다. 바꿀 때는 ALERT_WEBHOOK_FORMAT만 고친다.
 *
 * 실패는 RestClientException으로 그대로 올린다. 받는 사람별로 기록을 남기는 건 부르는 쪽 몫이다.
 */
@Component
public class WebhookSender {

    public enum Format { DISCORD, SLACK }

    private final RestClient restClient;
    private final String url;
    private final Format format;

    @Autowired
    public WebhookSender(@Value("${app.alert.webhook-url:}") String url,
                         @Value("${app.alert.webhook-format:DISCORD}") Format format) {
        // 메신저가 응답하지 않을 때 예약 작업이 붙잡혀 다음 받는 사람이 밀리지 않게 시간 제한을 둔다
        this(RestClient.builder().requestFactory(timeoutFactory()), url, format);
    }

    /** 테스트에서 MockRestServiceServer를 붙인 builder를 넘기기 위한 생성자. */
    WebhookSender(RestClient.Builder builder, String url, Format format) {
        this.restClient = builder.build();
        this.url = url.trim();
        this.format = format;
    }

    public boolean isConfigured() {
        return !url.isEmpty();
    }

    public Format format() {
        return format;
    }

    public void send(String text) {
        try {
            post(text);
        } catch (HttpClientErrorException.TooManyRequests e) {
            // 웹훅은 짧은 시간에 많이 보내면 429로 막는다. 그대로 두면 뒤쪽 받는 사람이 그날 알림을 못 받는다.
            // 메신저가 알려 준 만큼 기다렸다가 한 번만 다시 보낸다
            // ponytail: 재시도 1회. 받는 사람이 수백 명으로 늘면 전송 사이에 간격을 두는 쪽으로 바꾼다
            try {
                Thread.sleep(retryAfter(e));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw e;
            }
            post(text);
        }
    }

    /** Retry-After(초). 없거나 읽을 수 없으면 1초, 예약 작업을 오래 붙잡지 않게 최대 10초. */
    private static Duration retryAfter(HttpClientErrorException e) {
        String header = e.getResponseHeaders() == null ? null : e.getResponseHeaders().getFirst(HttpHeaders.RETRY_AFTER);
        try {
            double seconds = Double.parseDouble(header == null ? "1" : header);
            return Duration.ofMillis((long) (Math.min(Math.max(seconds, 0), 10) * 1000));
        } catch (NumberFormatException ignored) {
            return Duration.ofSeconds(1);
        }
    }

    private void post(String text) {
        restClient.post()
                .uri(url)
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload(text))
                .retrieve()
                .toBodilessEntity();
    }

    private Map<String, Object> payload(String text) {
        return switch (format) {
            // 할 일 제목은 관리자 입력이라 @everyone 같은 글자가 들어올 수 있다. 멘션 해석을 끈다
            case DISCORD -> Map.of("content", text, "allowed_mentions", Map.of("parse", List.of()));
            // 슬랙은 <, >, &를 제어 문자로 쓴다(<!channel> 등). 공식 안내대로 이 셋만 바꾼다
            case SLACK -> Map.of("text", text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"));
        };
    }

    private static SimpleClientHttpRequestFactory timeoutFactory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        return factory;
    }
}
