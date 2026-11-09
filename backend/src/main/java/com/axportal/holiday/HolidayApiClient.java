package com.axportal.holiday;

import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 공공데이터포털 "한국천문연구원 특일 정보"의 공휴일(getRestDeInfo) 조회.
 * 외부 호출만 맡고 저장은 하지 않는다. 업무 규칙 테스트가 실제 API에 의존하지 않게 분리했다.
 */
@Component
public class HolidayApiClient {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String apiKey;

    @Autowired
    public HolidayApiClient(ObjectMapper objectMapper,
                            @Value("${app.holiday.base-url}") String baseUrl,
                            @Value("${app.holiday.api-key:}") String apiKey) {
        // 외부 API가 응답하지 않을 때 예약 작업이 계속 붙잡히지 않게 시간 제한을 둔다
        this(RestClient.builder().requestFactory(timeoutFactory()), objectMapper, baseUrl, apiKey);
    }

    /** 테스트에서 MockRestServiceServer를 붙인 builder를 넘기기 위한 생성자. */
    HolidayApiClient(RestClient.Builder builder, ObjectMapper objectMapper, String baseUrl, String apiKey) {
        this.restClient = builder.build();
        this.objectMapper = objectMapper;
        this.baseUrl = baseUrl;
        this.apiKey = apiKey.trim();
    }

    public boolean isConfigured() {
        return !apiKey.isEmpty();
    }

    /** 해당 연도에서 실제로 쉬는 날(isHoliday=Y)만 돌려준다. 쉬지 않는 날(isHoliday=N)은 뺀다. 휴일 여부는 해마다 제공 측 값을 따른다. */
    public List<Holiday> fetch(int year) {
        // .env에는 이미 인코딩된 키(Encoding 키)를 둔다.
        // 문자열 URI로 넘기면 RestClient가 %를 %25로 한 번 더 인코딩해 키 오류가 나므로 URI 객체로 넘긴다
        // 활용가이드 v1.4: solMonth는 선택이라 연도만 주면 1년치가 온다. 기본 10건이라 numOfRows를 늘린다
        URI uri = URI.create(baseUrl + "?ServiceKey=" + apiKey
                + "&solYear=" + year + "&numOfRows=100&_type=json");

        String body;
        try {
            body = restClient.get().uri(uri).retrieve().body(String.class);
        } catch (RestClientException e) {
            // 연결 오류 메시지에는 요청 URL(키 포함)이 들어간다. 로그에 키가 남지 않게 종류만 남긴다
            throw new HolidayApiException("공휴일 API 호출 실패: " + e.getClass().getSimpleName());
        }
        return parse(body);
    }

    private List<Holiday> parse(String body) {
        JsonNode root;
        try {
            root = objectMapper.readTree(body == null ? "" : body);
        } catch (JacksonException e) {
            // 키 오류 등은 _type=json을 줘도 HTTP 200 + XML로 온다. 상태 코드만 보고 성공으로 판단하면 안 된다
            throw new HolidayApiException("공휴일 API가 JSON이 아닌 응답을 보냈습니다: " + abbreviate(body));
        }

        JsonNode header = root.path("response").path("header");
        if (!"00".equals(header.path("resultCode").asString())) {
            throw new HolidayApiException("공휴일 API 오류 resultCode="
                    + header.path("resultCode").asString() + " " + header.path("resultMsg").asString());
        }

        // 결과가 0건이면 items가 빈 문자열, 1건이면 item이 배열이 아닌 객체로 온다
        JsonNode item = root.path("response").path("body").path("items").path("item");
        List<JsonNode> items = new ArrayList<>();
        if (item.isArray()) {
            item.forEach(items::add);
        } else if (item.isObject()) {
            items.add(item);
        }

        List<Holiday> holidays = new ArrayList<>();
        for (JsonNode node : items) {
            if ("Y".equals(node.path("isHoliday").asString())) {
                LocalDate date = LocalDate.parse(node.path("locdate").asString(), DateTimeFormatter.BASIC_ISO_DATE);
                holidays.add(new Holiday(date, node.path("dateName").asString().trim(), Holiday.Source.API));
            }
        }
        return holidays;
    }

    private static String abbreviate(String body) {
        if (body == null) {
            return "(본문 없음)";
        }
        String oneLine = body.replaceAll("\\s+", " ");
        return oneLine.length() > 200 ? oneLine.substring(0, 200) + "..." : oneLine;
    }

    private static SimpleClientHttpRequestFactory timeoutFactory() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        return factory;
    }

    /** 외부 API 실패. 관리자 수동 갱신 API에서는 502 HOLIDAY_PROVIDER_UNAVAILABLE로 바꿔 응답한다. */
    public static class HolidayApiException extends RuntimeException {
        public HolidayApiException(String message) {
            super(message);
        }
    }
}
