package com.axportal.common.security;

import com.axportal.user.UserRepository;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final RestAuthenticationEntryPoint authenticationEntryPoint;
    private final RestAccessDeniedHandler accessDeniedHandler;
    private final UserRepository userRepository;

    @Value("${app.session.max-age}")
    private Duration sessionMaxAge;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                // 세션 쿠키 기반이므로 CSRF를 켜둔다.
                // 토큰은 /auth/config로 내보내고 FE 가 X-CSRF-Token 헤더로 돌려준다.
                // 기본 핸들러는 요청마다 토큰 값을 바꾸므로(XOR), 한번 받아 재사용하는
                // 이 계약에 맞게 평문 핸들러를 쓴다.
                .csrf(csrf -> csrf
                        .csrfTokenRepository(new HttpSessionCsrfTokenRepository())
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))

                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/auth/config", "/api/auth/login").permitAll()
                        .requestMatchers("/actuator/health").permitAll()
                        .anyRequest().authenticated())

                .exceptionHandling(e -> e
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))

                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .addFilterBefore(new UserStatusFilter(userRepository), AuthorizationFilter.class)
                // 최대 세션 시간을 상태 검사보다 먼저 본다. 만료된 세션이면 DB 상태 조회 전에 인증을 비운다(#71).
                // 기준을 UserStatusFilter로 두어 순서가 추가하는 차례에 기대지 않게 한다.
                // UserStatusFilter 등록보다 앞에 쓰면 기동이 실패해 바로 드러난다
                .addFilterBefore(new SessionMaxAgeFilter(sessionMaxAge), UserStatusFilter.class);

        return http.build();
    }

    /** 로그인 성공 시 인증 정보를 세션에 저장하는 데 쓴다. */
    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }
}