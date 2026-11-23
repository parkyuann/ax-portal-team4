package com.axportal.document.index;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** NLP 색인 서비스 연결 설정. */
@ConfigurationProperties(prefix = "app.nlp")
public record NlpProperties(
        String baseUrl,
        Duration connectTimeout,
        Duration readTimeout) {
}
