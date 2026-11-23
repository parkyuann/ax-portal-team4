package com.axportal.document.index;

import java.net.http.HttpClient;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(NlpProperties.class)
public class NlpClientConfig {

    /**
     * NLP 색인 서비스 호출용 RestClient.
     * 타임아웃을 반드시 둔다. 없으면 NLP 가 응답하지 않을 때
     * 호출한 스레드가 무한히 묶인다.
     */
    @Bean
    public RestClient nlpRestClient(NlpProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .build();

        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(properties.readTimeout());

        return RestClient.builder()
                .baseUrl(properties.baseUrl())
                .requestFactory(factory)
                .build();
    }
}
