package com.axportal.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.axportal.holiday.Holiday;
import com.axportal.holiday.HolidayRepository;
import com.axportal.knowledge.IntentExampleRepository;
import com.axportal.knowledge.IntentRepository;
import com.axportal.knowledge.QaItemRepository;
import com.axportal.knowledge.domain.Intent;
import com.axportal.knowledge.domain.IntentExample;
import com.axportal.knowledge.domain.IntentTargetType;
import com.axportal.knowledge.domain.QaItem;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * 내보내기(IMP05)가 만든 파일을 가져오기(IMP06)가 그대로 받아들이는지 본다.
 * 두 쪽의 필드 이름·키 정규화·참조 방식이 어긋나면 여기서 드러난다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class ExportImportRoundTripTest {

    private static final List<String> KINDS = List.of("qa", "intents", "settings");

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired ObjectMapper objectMapper;
    @Autowired SettingsExportService exportService;
    @Autowired HolidayRepository holidayRepository;
    @Autowired QaItemRepository qaItemRepository;
    @Autowired IntentRepository intentRepository;
    @Autowired IntentExampleRepository exampleRepository;

    @BeforeEach
    void 데이터를_만든다() {
        Long business = jdbc.queryForObject("SELECT id FROM businesses WHERE code = 'TBIZ'", Long.class);
        Long qa1 = qaItemRepository.saveAndFlush(
                QaItem.create(business, "QA-1", "질문 1", "답 1", null, null, true)).getId();
        qaItemRepository.saveAndFlush(QaItem.create(business, "QA-2", "질문 2", "답 2", null, null, false));
        Long in1 = intentRepository.saveAndFlush(Intent.create(business, "IN-1", "의도 1",
                IntentTargetType.QA, qa1, null, null, true)).getId();
        exampleRepository.saveAndFlush(IntentExample.create(in1, "예시 1"));
        IntentExample off = IntentExample.create(in1, "예시 2");
        off.changeActive(false);
        exampleRepository.saveAndFlush(off);
        intentRepository.saveAndFlush(Intent.create(business, "IN-2", "꺼진 의도",
                IntentTargetType.QA, qa1, null, null, false));
        holidayRepository.saveAndFlush(new Holiday(LocalDate.parse("2027-03-01"), "삼일절", Holiday.Source.MANUAL));
        holidayRepository.saveAndFlush(new Holiday(LocalDate.parse("2027-08-15"), "광복절", Holiday.Source.MANUAL));
    }

    private Long adminId() {
        return jdbc.queryForObject("SELECT id FROM users WHERE email = 't-admin@example.com'", Long.class);
    }

    private String export(String kind) {
        return objectMapper.writeValueAsString(exportService.export(adminId(), kind, null));
    }

    private MockHttpSession loginAsAdmin() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"t-admin@example.com","name":"테스트관리자"}""")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private String preview(MockHttpSession session, String kind, String json) throws Exception {
        return mockMvc.perform(multipart("/api/admin/import")
                        .file(new MockMultipartFile("file", kind + ".json", "application/json",
                                json.getBytes(StandardCharsets.UTF_8)))
                        .param("kind", kind).param("dryRun", "true")
                        .session(session).with(csrf()))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private void apply(MockHttpSession session, String body, String key) throws Exception {
        mockMvc.perform(post("/api/admin/imports/{id}/apply", (String) JsonPath.read(body, "$.id"))
                        .session(session).with(csrf())
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"skipErrorRows":false,"previewRevision":"%s"}"""
                                .formatted((String) JsonPath.read(body, "$.previewRevision"))))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("내보낸 파일을 그대로 가져오면 바뀌는 것이 없다")
    void 내보낸_파일을_그대로_가져오면_바뀌는_것이_없다() throws Exception {
        MockHttpSession admin = loginAsAdmin();
        for (String kind : KINDS) {
            String json = export(kind);
            int size = JsonPath.read(json, "$.records.length()");
            String body = preview(admin, kind, json);

            assertThat((Integer) JsonPath.read(body, "$.counts.unchanged")).as(kind).isEqualTo(size);
            assertThat((Integer) JsonPath.read(body, "$.counts.added")).as(kind).isZero();
            assertThat((Integer) JsonPath.read(body, "$.counts.changed")).as(kind).isZero();
            assertThat((Integer) JsonPath.read(body, "$.counts.error")).as(kind).isZero();
        }
    }

    @Test
    @DisplayName("비운 뒤 내보낸 파일을 가져오면 같은 내용으로 돌아온다")
    void 비운_뒤_가져오면_같은_내용으로_돌아온다() throws Exception {
        Map<String, String> exported = new LinkedHashMap<>();
        for (String kind : KINDS) {
            exported.put(kind, export(kind));
        }

        // 참조의 반대 순서로 비운다
        exampleRepository.deleteAll();
        intentRepository.deleteAll();
        qaItemRepository.deleteAll();
        holidayRepository.deleteAll(holidayRepository.findBySourceOrderByDateAscIdAsc(Holiday.Source.MANUAL));
        em.flush();
        em.clear();

        // 의도가 Q&A를 가리키므로 KINDS 순서(qa, intents, settings)대로 가져온다
        MockHttpSession admin = loginAsAdmin();
        for (String kind : KINDS) {
            String body = preview(admin, kind, exported.get(kind));
            int size = JsonPath.read(exported.get(kind), "$.records.length()");
            assertThat((Integer) JsonPath.read(body, "$.counts.added")).as(kind).isEqualTo(size);
            assertThat((Integer) JsonPath.read(body, "$.counts.error")).as(kind).isZero();
            apply(admin, body, "round-" + kind);
        }
        em.flush();
        em.clear();

        for (String kind : KINDS) {
            Object before = JsonPath.read(exported.get(kind), "$.records");
            Object after = JsonPath.read(export(kind), "$.records");
            assertThat(after).as(kind).isEqualTo(before);
        }
    }
}
