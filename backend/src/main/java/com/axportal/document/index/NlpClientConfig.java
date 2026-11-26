package com.axportal.document.index;

import com.axportal.common.nlp.NlpRestClients;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(NlpProperties.class)
public class NlpClientConfig {

    /**
     * NLP 색인 서비스 호출용 RestClient.
     * 타임아웃을 반드시 둔다. 없으면 NLP 가 응답하지 않을 때
     * 호출한 스레드가 무한히 묶인다.
     *
     * 검색·예시 준비 클라이언트와 같은 NlpRestClients로 만들어 서비스 토큰(app.nlp.token)이
     * 똑같이 붙는다. 토큰이 비어 있으면 헤더를 붙이지 않는다.
     */
    @Bean
    public RestClient nlpRestClient(NlpProperties properties,
                                    @Value("${app.nlp.token:}") String token) {
        return NlpRestClients.create(RestClient.builder(), properties.baseUrl(),
                properties.connectTimeout(), properties.readTimeout(), token);
    }
}