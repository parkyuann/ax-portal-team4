package com.axportal.document.index;

import com.axportal.document.index.dto.JobStatus;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.ResourceAccessException;

import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 임시 수동 트리거의 권한 검사와 오류 구분.
 *
 * 경로가 /api/admin으로 시작해도 SecurityConfig가 접두사로 걸러 주지 않아
 * 컨트롤러에서 직접 검사한다. 그 검사가 실제로 도는지 확인한다.
 *
 * NlpIndexClient는 가짜로 바꾼다. 진짜를 쓰면 NLP 서버가 떠 있어야 테스트가 돌고,
 * 그쪽 상태에 따라 결과가 흔들린다. 여기서 보려는 것은 클라이언트가 돌려준 값을
 * 컨트롤러가 어떤 응답으로 바꾸는지다.
 */
@SpringBootTest(properties = {
        "app.auth.mode=demo",
        "app.nlp.manual-trigger=true"
})
@AutoConfigureMockMvc
@Sql("/permission-fixture.sql")
@Transactional
class NlpIndexTriggerControllerTest {

    private static final String INDEX_BODY = """
            {"documentId":"1","fileVersion":1,
             "storagePath":"/app/data/uploads/x.pdf",
             "fileHash":"abc","fileSize":1}""";

    @Autowired MockMvc mockMvc;
    @MockitoBean NlpIndexClient nlpIndexClient;

    private MockHttpSession login(String email, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","name":"%s"}""".formatted(email, name))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private MockHttpSession loginAsAdmin() throws Exception {
        return login("t-admin@example.com", "테스트관리자");
    }

    // =====================================================
    // 권한
    // =====================================================

    @Test
    @DisplayName("관리자가 아니면 색인을 요청할 수 없다")
    void 관리자가_아니면_색인을_요청할_수_없다() throws Exception {
        MockHttpSession session = login("t-lead1@example.com", "테스트리더1");

        mockMvc.perform(post("/api/admin/nlp/index")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(INDEX_BODY)
                        .with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("관리자가 아니면 작업 상태를 볼 수 없다")
    void 관리자가_아니면_작업_상태를_볼_수_없다() throws Exception {
        MockHttpSession session = login("t-lead1@example.com", "테스트리더1");

        mockMvc.perform(get("/api/admin/nlp/jobs/job-1").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("로그인하지 않으면 401이다")
    void 로그인하지_않으면_거부한다() throws Exception {
        mockMvc.perform(get("/api/admin/nlp/jobs/job-1"))
                .andExpect(status().isUnauthorized());
    }

    // =====================================================
    // 작업 상태 조회의 오류 구분
    // =====================================================

    @Test
    @DisplayName("관리자는 작업 상태를 볼 수 있다")
    void 관리자는_작업_상태를_볼_수_있다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        given(nlpIndexClient.getJobStatus("job-1")).willReturn(Optional.of(
                new JobStatus("READY", null, "iv-1", 12, 3, "example-model", "rev1", 1024)));

        mockMvc.perform(get("/api/admin/nlp/jobs/job-1").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.indexVersionId").value("iv-1"))
                .andExpect(jsonPath("$.chunkCount").value(12));
    }

    @Test
    @DisplayName("없는 작업은 404이고 재시도 대상이 아니다")
    void 없는_작업은_404다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        // NLP가 정상 응답했고 그런 작업이 없다고 말한 경우다. 다시 물어도 결과가 같다
        given(nlpIndexClient.getJobStatus("job-none")).willReturn(Optional.empty());

        mockMvc.perform(get("/api/admin/nlp/jobs/job-none").session(session))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.error.retryable").value(false));
    }

    @Test
    @DisplayName("NLP에 닿지 못하면 503이고 재시도 대상이다")
    void NLP에_닿지_못하면_503이다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        // 작업이 있는지 없는지 모르는 상태다. 404로 내보내면 스케줄러가 폴링을 멈춘다
        given(nlpIndexClient.getJobStatus("job-1")).willThrow(
                new NlpUnavailableException(new ResourceAccessException("연결 거부")));

        mockMvc.perform(get("/api/admin/nlp/jobs/job-1").session(session))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("SERVICE_UNAVAILABLE"))
                .andExpect(jsonPath("$.error.retryable").value(true));
    }

    @Test
    @DisplayName("색인 접수 중 NLP에 닿지 못하면 503이다")
    void 색인_접수에_실패하면_503이다() throws Exception {
        MockHttpSession session = loginAsAdmin();
        // 전에는 전용 핸들러가 없어 500 INTERNAL_ERROR로 나갔다. 포털 버그처럼 보였다
        given(nlpIndexClient.requestIndex(org.mockito.ArgumentMatchers.any())).willThrow(
                new NlpUnavailableException(new ResourceAccessException("연결 거부")));

        mockMvc.perform(post("/api/admin/nlp/index")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(INDEX_BODY)
                        .with(csrf()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("SERVICE_UNAVAILABLE"))
                .andExpect(jsonPath("$.error.retryable").value(true));
    }
}