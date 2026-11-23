package com.axportal.ask;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.axportal.ask.NlpSearchClient.SearchRequest;
import com.axportal.ask.NlpSearchClient.SearchResult;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

/**
 * ASK01이 NLP에 보내는 범위. 허용 문서와 활성 예시를 현재 DB에서 골라 싣는지 본다.
 *
 * NLP는 목으로 바꾸고 서비스가 만든 요청만 붙잡아 확인한다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class AskSearchRequestTest {

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean NlpSearchClient nlpSearchClient;

    @BeforeEach
    void emptyResult() {
        given(nlpSearchClient.search(any())).willReturn(SearchResult.empty());
    }

    private MockHttpSession user() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"t-active@example.com","name":"테스트활성1"}""")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private Long businessId() {
        return jdbc.queryForObject("SELECT id FROM businesses WHERE code = 'TBIZ'", Long.class);
    }

    private Long insertOtherBusiness() {
        jdbc.update("""
                INSERT INTO businesses (code, name, display_order, active)
                VALUES ('TBIZ2', '다른 사업', 2, true)""");
        return jdbc.queryForObject("SELECT id FROM businesses WHERE code = 'TBIZ2'", Long.class);
    }

    /** 색인이 끝나 검색이 쓰는 문서(current_index_version_id 있음)를 만든다. */
    private Long insertDocument(Long businessId, String title, boolean active, boolean indexed) {
        jdbc.update("""
                INSERT INTO document_types (business_id, code, name, display_order, active)
                VALUES (?, ?, '지침', 1, true)""", businessId, "T" + title);
        Long type = jdbc.queryForObject(
                "SELECT id FROM document_types WHERE business_id = ? AND code = ?",
                Long.class, businessId, "T" + title);
        jdbc.update("""
                INSERT INTO documents
                    (business_id, title, document_type_id, effective_date, source_type,
                     storage_path, file_name, file_size, index_status, active, created_by)
                VALUES (?, ?, ?, DATE '2026-11-01', 'FILE', ?, ?, 1024, 'READY', ?,
                        (SELECT id FROM users WHERE email = 't-admin@example.com'))
                """, businessId, title, type, "docs/" + title + ".pdf", title + ".pdf", active);
        Long id = jdbc.queryForObject(
                "SELECT id FROM documents WHERE business_id = ? AND title = ?",
                Long.class, businessId, title);
        if (indexed) {
            jdbc.update("""
                    INSERT INTO document_index_versions
                        (document_id, file_version, embedding_model, embedding_model_revision,
                         embedding_dim, chunk_count, page_count, completed_at)
                    VALUES (?, 1, 'm', 'r', 384, 1, 1, now())""", id);
            Long version = jdbc.queryForObject(
                    "SELECT id FROM document_index_versions WHERE document_id = ?",
                    Long.class, id);
            jdbc.update("UPDATE documents SET current_index_version_id = ? WHERE id = ?",
                    version, id);
        }
        return id;
    }

    private Long insertIntent(Long businessId, String key, boolean active) {
        jdbc.update("""
                INSERT INTO intents (business_id, intent_key, name, target_type,
                                     target_screen_path, active)
                VALUES (?, ?, '의도', 'SCREEN', '/tasks', ?)""", businessId, key, active);
        return jdbc.queryForObject(
                "SELECT id FROM intents WHERE business_id = ? AND intent_key = ?",
                Long.class, businessId, key);
    }

    private void insertExample(Long intentId, String question, boolean active) {
        jdbc.update("""
                INSERT INTO intent_examples (intent_id, question, active)
                VALUES (?, ?, ?)""", intentId, question, active);
    }

    private SearchRequest ask(String question) throws Exception {
        mockMvc.perform(post("/api/ask")
                        .session(user())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessId":"%d","question":"%s"}""".formatted(
                                businessId(), question))
                        .with(csrf()))
                .andExpect(status().isOk());
        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(nlpSearchClient).search(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("허용 문서는 같은 사업의 활성 파일 문서 중 색인이 있는 것만 보낸다")
    void 허용_문서는_검색_가능한_문서만() throws Exception {
        Long business = businessId();
        Long other = insertOtherBusiness();
        Long searchable = insertDocument(business, "가", true, true);
        insertDocument(business, "나", true, false);
        insertDocument(business, "다", false, true);
        insertDocument(other, "라", true, true);

        SearchRequest request = ask("출결 기준이 뭐예요");

        assertThat(request.allowedDocumentIds()).containsExactly(searchable);
        assertThat(request.businessId()).isEqualTo(business);
        assertThat(request.question()).isEqualTo("출결 기준이 뭐예요");
    }

    @Test
    @DisplayName("예시는 같은 사업의 활성 의도에 속한 활성 예시만 id 순으로 보낸다")
    void 예시는_활성만_id_순서로() throws Exception {
        Long business = businessId();
        Long other = insertOtherBusiness();
        Long active = insertIntent(business, "a", true);
        Long inactive = insertIntent(business, "b", false);
        Long otherIntent = insertIntent(other, "c", true);
        insertExample(active, "첫째", true);
        insertExample(active, "내려간 예시", false);
        insertExample(active, "둘째", true);
        insertExample(inactive, "내려간 의도의 예시", true);
        insertExample(otherIntent, "다른 사업의 예시", true);

        SearchRequest request = ask("질문");

        assertThat(request.examples())
                .extracting(ExampleRef::intentId, ExampleRef::question)
                .containsExactly(tuple(active, "첫째"), tuple(active, "둘째"));
        // 준비 호출이 예시 id를 쓰므로 id가 채워져 있고 오름차순이어야 한다
        assertThat(request.examples()).extracting(ExampleRef::id)
                .doesNotContainNull()
                .isSorted();
    }

    @Test
    @DisplayName("문서도 예시도 없으면 빈 목록으로 보낸다")
    void 아무것도_없으면_빈_목록() throws Exception {
        SearchRequest request = ask("질문");

        assertThat(request.allowedDocumentIds()).isEqualTo(List.of());
        assertThat(request.examples()).isEqualTo(List.of());
    }
}
