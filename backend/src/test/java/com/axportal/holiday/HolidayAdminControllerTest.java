package com.axportal.holiday;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.axportal.common.audit.AuditLog;
import com.axportal.common.audit.AuditLogRepository;
import com.axportal.common.security.UserPrincipal;
import com.axportal.user.UserRepository;
import com.axportal.user.UserRoleRepository;
import com.axportal.user.domain.AuthProviderType;
import com.axportal.user.domain.Role;
import com.axportal.user.domain.ScopeType;
import com.axportal.user.domain.User;
import com.axportal.user.domain.UserRole;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * OPS01~04 공휴일 관리 API. 권한은 화면이 아니라 서버가 막는지를 실제 보안 필터를 거쳐 확인한다.
 * 실제 DB에 저장하고 테스트마다 롤백한다. 외부 공휴일 API는 가짜로 바꾼다.
 */
@SpringBootTest(properties = "app.auth.mode=demo")
@Transactional
class HolidayAdminControllerTest {

    private static final LocalDate NOV_20 = LocalDate.of(2026, 11, 20);

    @MockitoBean
    private HolidayApiClient apiClient;

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private HolidayRepository holidayRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserRoleRepository userRoleRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    private MockMvc mvc;
    private RequestPostProcessor admin;
    private RequestPostProcessor nonAdmin;

    @BeforeEach
    void setUp() {
        // 실제 필터 체인(인증, CSRF, 사용자 상태 검사)을 그대로 태운다
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        admin = loginAs(activeUser("admin@example.com"), Role.ADMIN);
        nonAdmin = loginAs(activeUser("member@example.com"), null);
    }

    @Test
    void 관리자가_아니면_공휴일_API를_모두_쓸_수_없다() throws Exception {
        Holiday manual = holidayRepository.save(new Holiday(NOV_20, "회사 휴무일 1", Holiday.Source.MANUAL));

        mvc.perform(get("/api/admin/holidays").param("year", "2026").with(nonAdmin))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/holidays").with(nonAdmin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"2026-11-21\",\"name\":\"회사 휴무일 2\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/admin/holidays/{id}", manual.getId()).with(nonAdmin).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/holidays/refresh").with(nonAdmin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"year\":2026}"))
                .andExpect(status().isForbidden());

        assertThat(holidayRepository.findAll()).hasSize(1);
    }

    @Test
    void CSRF_토큰이_없으면_관리자라도_추가할_수_없다() throws Exception {
        mvc.perform(post("/api/admin/holidays").with(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"2026-11-20\",\"name\":\"회사 휴무일 1\"}"))
                .andExpect(status().isForbidden());

        assertThat(holidayRepository.findAll()).isEmpty();
    }

    @Test
    void 관리자는_회사_휴무일을_추가하고_목록에서_출처와_함께_본다() throws Exception {
        holidayRepository.save(new Holiday(LocalDate.of(2026, 10, 3), "개천절", Holiday.Source.API));

        mvc.perform(post("/api/admin/holidays").with(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"2026-11-20\",\"name\":\"회사 휴무일 1\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.date").value("2026-11-20"))
                .andExpect(jsonPath("$.source").value("MANUAL"));

        // 월을 주면 그 달만 보인다
        mvc.perform(get("/api/admin/holidays").param("year", "2026").param("month", "11").with(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].name").value("회사 휴무일 1"))
                .andExpect(jsonPath("$.items[0].source").value("MANUAL"));
        mvc.perform(get("/api/admin/holidays").param("year", "2026").with(admin))
                .andExpect(jsonPath("$.items.length()").value(2));

        assertThat(auditActions()).contains("HOLIDAY_CREATE");
    }

    @Test
    void 이미_쉬는_날인_날짜에는_회사_휴무일을_추가하지_않는다() throws Exception {
        // 공휴일과 겹치는 날을 또 넣으면 목록에 같은 날이 두 줄 생기고 관리자가 헷갈린다
        holidayRepository.save(new Holiday(NOV_20, "공휴일 1", Holiday.Source.API));

        mvc.perform(post("/api/admin/holidays").with(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"2026-11-20\",\"name\":\"회사 휴무일 1\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("HOLIDAY_ALREADY_EXISTS"))
                .andExpect(jsonPath("$.error.fields[0].message").value("이미 '공휴일 1'(으)로 등록된 날짜입니다."));

        assertThat(holidayRepository.findAll()).hasSize(1);
    }

    @Test
    void 이름이_비었거나_연도가_범위_밖이면_422() throws Exception {
        mvc.perform(post("/api/admin/holidays").with(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"date\":\"2026-11-20\",\"name\":\"  \"}"))
                .andExpect(status().isUnprocessableContent());
        mvc.perform(get("/api/admin/holidays").param("year", "1999").with(admin))
                .andExpect(status().isUnprocessableContent());
        mvc.perform(get("/api/admin/holidays").param("year", "2026").param("month", "13").with(admin))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    void 회사_휴무일은_지우고_감사_로그를_남긴다() throws Exception {
        Holiday manual = holidayRepository.save(new Holiday(NOV_20, "회사 휴무일 1", Holiday.Source.MANUAL));

        mvc.perform(delete("/api/admin/holidays/{id}", manual.getId()).with(admin).with(csrf()))
                .andExpect(status().isNoContent());

        assertThat(holidayRepository.findById(manual.getId())).isEmpty();
        // 행이 사라지면 숫자 id는 의미가 없어 무엇을 지웠는지 날짜로 남긴다
        assertThat(auditLogRepository.findAll())
                .anyMatch(log -> log.getAction().equals("HOLIDAY_DELETE") && log.getTargetId().equals("2026-11-20"));
    }

    @Test
    void 공휴일_API로_받은_날은_지울_수_없다() throws Exception {
        // 지워도 다음 자동 갱신 때 다시 들어오므로 지우는 의미가 없다
        Holiday api = holidayRepository.save(new Holiday(NOV_20, "공휴일 1", Holiday.Source.API));

        mvc.perform(delete("/api/admin/holidays/{id}", api.getId()).with(admin).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("HOLIDAY_NOT_MANUAL"));
        mvc.perform(delete("/api/admin/holidays/{id}", api.getId() + 999).with(admin).with(csrf()))
                .andExpect(status().isNotFound());

        assertThat(holidayRepository.findById(api.getId())).isPresent();
    }

    @Test
    void 수동_갱신은_추가된_건수를_돌려준다() throws Exception {
        when(apiClient.isConfigured()).thenReturn(true);
        when(apiClient.fetch(2026)).thenReturn(List.of(new Holiday(NOV_20, "공휴일 1", Holiday.Source.API)));

        mvc.perform(post("/api/admin/holidays/refresh").with(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"year\":2026}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.added").value(1))
                .andExpect(jsonPath("$.unchanged").value(0));

        assertThat(auditActions()).contains("HOLIDAY_REFRESH");
    }

    @Test
    void 외부_API가_실패하면_502이고_아무것도_바꾸지_않는다() throws Exception {
        when(apiClient.isConfigured()).thenReturn(true);
        when(apiClient.fetch(2026)).thenThrow(new HolidayApiClient.HolidayApiException("테스트용 실패"));

        mvc.perform(post("/api/admin/holidays/refresh").with(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"year\":2026}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error.code").value("HOLIDAY_PROVIDER_UNAVAILABLE"))
                .andExpect(jsonPath("$.error.retryable").value(true));

        assertThat(holidayRepository.findAll()).isEmpty();
    }

    @Test
    void API_키가_없으면_외부를_부르지_않고_설정_필요로_알린다() throws Exception {
        // 데모 환경처럼 키를 아직 받지 않은 경우. 다시 시도해도 풀리지 않으므로 일시 장애와 구분한다
        when(apiClient.isConfigured()).thenReturn(false);

        mvc.perform(post("/api/admin/holidays/refresh").with(admin).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"year\":2026}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("HOLIDAY_PROVIDER_NOT_CONFIGURED"))
                .andExpect(jsonPath("$.error.retryable").value(false));

        verify(apiClient, never()).fetch(2026);
    }

    private User activeUser(String email) {
        User user = User.createPending(AuthProviderType.TEST, email, email, "예시 사용자");
        user.approve(null);
        return userRepository.save(user);
    }

    private RequestPostProcessor loginAs(User user, Role role) {
        if (role != null) {
            userRoleRepository.save(UserRole.of(user.getId(), role, ScopeType.GLOBAL, null));
        }
        // 실제 로그인(AuthController)이 세션에 넣는 것과 같은 모양의 인증 정보
        return authentication(new UsernamePasswordAuthenticationToken(
                new UserPrincipal(user.getId(), user.getEmail()), null,
                List.of(new SimpleGrantedAuthority("ROLE_ACTIVE"))));
    }

    private List<String> auditActions() {
        return auditLogRepository.findAll().stream().map(AuditLog::getAction).toList();
    }
}
