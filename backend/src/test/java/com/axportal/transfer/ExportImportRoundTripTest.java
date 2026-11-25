package com.axportal.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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
    @Test
    void 동일한_PDF를_다른_ID로_등록하면_QA와_DOC를_다시_연결한다() throws Exception {
        Long business = jdbc.queryForObject("SELECT id FROM businesses WHERE code = 'TBIZ'", Long.class);
        String hash = "a".repeat(64);
        Long source = insertFile(business, "원본", hash, 5);
        qaItemRepository.saveAndFlush(QaItem.create(business, "QA-PDF", "PDF 질문", "PDF 답", source, 3, true));
        Long intent = intentRepository.saveAndFlush(Intent.create(business, "IN-PDF", "PDF 의도",
                IntentTargetType.DOC, null, source, null, true)).getId();
        exampleRepository.saveAndFlush(IntentExample.create(intent, "PDF에 무엇이 있나요"));
        String qaFile = export("qa");
        String intentsFile = export("intents");

        jdbc.update("UPDATE documents SET file_hash = ?, version = version + 1 WHERE id = ?",
                "b".repeat(64), source);
        Long target = insertFile(business, "대상", hash, 5);
        Long other = jdbc.queryForObject("INSERT INTO businesses (code, name) VALUES ('OTHER', '다른 사업') RETURNING id",
                Long.class);
        insertFile(other, "다른 사업 PDF", hash, 5);
        em.clear();

        MockHttpSession admin = loginAsAdmin();
        String qa = preview(admin, "qa", qaFile);
        String intents = preview(admin, "intents", intentsFile);
        assertThat((Integer) JsonPath.read(qa, "$.counts.changed")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(intents, "$.counts.changed")).isEqualTo(1);
        apply(admin, qa, "restore-qa-pdf");
        apply(admin, intents, "restore-doc-intent");
        em.flush();
        em.clear();
        assertThat(jdbc.queryForObject("SELECT document_id FROM qa_items WHERE qa_key = 'QA-PDF'", Long.class))
                .isEqualTo(target);
        assertThat(jdbc.queryForObject("SELECT page_no FROM qa_items WHERE qa_key = 'QA-PDF'", Integer.class))
                .isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT target_document_id FROM intents WHERE id = ?", Long.class, intent))
                .isEqualTo(target);
        assertThat((Integer) JsonPath.read(preview(admin, "qa", qaFile), "$.counts.unchanged")).isEqualTo(3);
    }

    @Test
    void 중복_누락_쪽_범위와_미리보기_이후_PDF_변경을_거절한다() throws Exception {
        Long business = jdbc.queryForObject("SELECT id FROM businesses WHERE code = 'TBIZ'", Long.class);
        String hash = "c".repeat(64);
        Long stable = insertFile(business, "PDF", hash, 3);
        MockHttpSession admin = loginAsAdmin();
        String file = """
                {"formatVersion":1,"kind":"qa","exportedAt":"2026-11-25T00:00:00Z","records":[
                  {"businessCode":"TBIZ","key":"QA-PDF","question":"질문","answer":"답","documentSha256":"%s","page":2}
                ]}
                """.formatted(hash);
        String before = preview(admin, "qa", file);
        assertThat((Integer) JsonPath.read(before, "$.counts.added")).isEqualTo(1);
        assertPreviewError(admin, file.replace("page\":2", "page\":4"), "PAGE_OUT_OF_RANGE");
        assertPreviewError(admin, file.replace(hash, "d".repeat(64)), "DOCUMENT_NOT_FOUND");
        insertFile(business, "같은 PDF", hash, 3);
        assertPreviewError(admin, file, "AMBIGUOUS_DOCUMENT");

        jdbc.update("UPDATE documents SET file_hash = ?, version = version + 1 WHERE id = ?", "e".repeat(64), stable);
        em.clear();
        mockMvc.perform(post("/api/admin/imports/{id}/apply", (String) JsonPath.read(before, "$.id"))
                        .session(admin).with(csrf()).header("Idempotency-Key", "stale-pdf-reference")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"skipErrorRows":false,"previewRevision":"%s"}
                                """.formatted((String) JsonPath.read(before, "$.previewRevision"))))
                .andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM qa_items WHERE qa_key = 'QA-PDF'", Integer.class))
                .isZero();
    }

    private void assertPreviewError(MockHttpSession admin, String file, String code) throws Exception {
        String preview = preview(admin, "qa", file);
        assertThat((Integer) JsonPath.read(preview, "$.counts.error")).isEqualTo(1);
        mockMvc.perform(get("/api/admin/imports/{id}", (String) JsonPath.read(preview, "$.id")).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.items[0].errors[0].code").value(code));
    }

    private Long insertFile(Long businessId, String title, String hash, int pages) {
        Long type = jdbc.queryForObject("""
                INSERT INTO document_types (business_id, code, name, display_order, active)
                VALUES (?, ?, '지침', 1, true) RETURNING id
                """, Long.class, businessId, "T-" + title);
        return jdbc.queryForObject("""
                INSERT INTO documents
                    (business_id, title, document_type_id, effective_date, source_type, storage_path,
                     file_name, file_size, index_status, page_count, file_hash, active, created_by)
                VALUES (?, ?, ?, DATE '2026-11-01', 'FILE', ?, 'sample.pdf', 1024, 'READY', ?, ?, true, ?)
                RETURNING id
                """, Long.class, businessId, title, type, "docs/" + title + ".pdf", pages, hash, adminId());
    }

}
