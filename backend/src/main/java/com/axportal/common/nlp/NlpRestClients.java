package com.axportal.common.nlp;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * NLP 호출용 RestClient를 만든다. 색인·검색·지식 준비 클라이언트가 같은 설정을 쓰도록
 * 한 곳에 둔다. 한쪽만 토큰을 빼먹는 일을 막으려는 것이다.
 *
 * 토큰은 환경변수로 받는 서비스 토큰이다(app.nlp.token). 비어 있으면 헤더를 붙이지 않는다.
 * 로컬 개발과 NLP 쪽이 아직 검증하지 않는 환경을 위한 것이다. 토큰 값은 로그에 남기지
 * 않는다.
 */
public final class NlpRestClients {

    private NlpRestClients() {
    }

    /** 주소, 타임아웃, 토큰을 모두 적용한 RestClient. */
    public static RestClient create(RestClient.Builder builder, String baseUrl,
                                    Duration connectTimeout, Duration readTimeout,
                                    String token) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(connectTimeout).build());
        factory.setReadTimeout(readTimeout);
        return withToken(builder, token).baseUrl(baseUrl).requestFactory(factory).build();
    }

    /** 토큰 헤더만 붙인다. 테스트가 가짜 서버를 붙일 때 쓴다. */
    public static RestClient.Builder withToken(RestClient.Builder builder, String token) {
        if (token != null && !token.isBlank()) {
            builder.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token.trim());
        }
        return builder;
    }
}
