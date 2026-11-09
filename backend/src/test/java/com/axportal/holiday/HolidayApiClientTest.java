package com.axportal.holiday;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/** 실제 API를 부르지 않고 응답 모양별 처리만 확인한다. 응답 예시는 공개된 공휴일 정보다. */
class HolidayApiClientTest {

    private static final String KEY = "ab%2Bcd%3D%3D";
    private static final String URL = "https://example.test/getRestDeInfo?ServiceKey=" + KEY
            + "&solYear=2025&numOfRows=100&_type=json";

    private MockRestServiceServer server;
    private HolidayApiClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new HolidayApiClient(builder, JsonMapper.builder().build(), "https://example.test/getRestDeInfo", KEY);
    }

    @Test
    void 여러_건이면_쉬는_날만_돌려주고_인코딩된_키를_다시_인코딩하지_않는다() {
        // requestTo가 URL 전체를 비교하므로 %2B가 %252B로 바뀌면 여기서 실패한다
        server.expect(requestTo(URL)).andRespond(withSuccess(json("""
                [{"dateName":"어린이날","isHoliday":"Y","locdate":20250505},
                 {"dateName":"부처님오신날","isHoliday":"Y","locdate":20250505},
                 {"dateName":"제헌절","isHoliday":"N","locdate":20250717}]
                """), MediaType.APPLICATION_JSON));

        List<Holiday> holidays = client.fetch(2025);

        assertThat(holidays).extracting(Holiday::getDate, Holiday::getName).containsExactly(
                tuple(LocalDate.of(2025, 5, 5), "어린이날"),
                tuple(LocalDate.of(2025, 5, 5), "부처님오신날"));
        assertThat(holidays).allMatch(holiday -> holiday.getSource() == Holiday.Source.API);
        server.verify();
    }

    @Test
    void 한_건이면_item이_객체로_와도_읽는다() {
        server.expect(requestTo(URL)).andRespond(withSuccess(json("""
                {"dateName":"1월1일","isHoliday":"Y","locdate":20250101}
                """), MediaType.APPLICATION_JSON));

        assertThat(client.fetch(2025)).extracting(Holiday::getDate).containsExactly(LocalDate.of(2025, 1, 1));
    }

    @Test
    void 결과가_없으면_빈_목록이다() {
        server.expect(requestTo(URL)).andRespond(withSuccess("""
                {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},
                 "body":{"items":"","numOfRows":100,"pageNo":1,"totalCount":0}}}
                """, MediaType.APPLICATION_JSON));

        assertThat(client.fetch(2025)).isEmpty();
    }

    @Test
    void 키_오류로_XML이_오면_실패로_본다() {
        server.expect(requestTo(URL)).andRespond(withSuccess("""
                <OpenAPI_ServiceResponse><cmmMsgHeader><errMsg>SERVICE ERROR</errMsg>
                <returnAuthMsg>SERVICE_KEY_IS_NOT_REGISTERED_ERROR</returnAuthMsg></cmmMsgHeader></OpenAPI_ServiceResponse>
                """, MediaType.TEXT_XML));

        assertThatThrownBy(() -> client.fetch(2025))
                .isInstanceOf(HolidayApiClient.HolidayApiException.class)
                .hasMessageContaining("SERVICE_KEY_IS_NOT_REGISTERED_ERROR");
    }

    @Test
    void 결과_코드가_00이_아니면_실패로_본다() {
        server.expect(requestTo(URL)).andRespond(withSuccess("""
                {"response":{"header":{"resultCode":"22","resultMsg":"LIMITED NUMBER OF SERVICE REQUESTS EXCEEDS ERROR."}}}
                """, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.fetch(2025))
                .isInstanceOf(HolidayApiClient.HolidayApiException.class)
                .hasMessageContaining("resultCode=22");
    }

    @Test
    void 연결_오류_메시지에_키가_남지_않는다() {
        server.expect(requestTo(URL)).andRespond(withException(new IOException("connect timed out")));

        assertThatThrownBy(() -> client.fetch(2025))
                .isInstanceOf(HolidayApiClient.HolidayApiException.class)
                .message().doesNotContain(KEY);
    }

    private static String json(String items) {
        return """
                {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},
                 "body":{"items":{"item":%s},"numOfRows":100,"pageNo":1,"totalCount":0}}}
                """.formatted(items);
    }
}
