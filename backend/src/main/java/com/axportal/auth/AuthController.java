package com.axportal.auth;

import com.axportal.auth.dto.AuthConfigResponse;
import com.axportal.auth.dto.LoginRequest;
import com.axportal.common.security.UserPrincipal;
import com.axportal.user.domain.User;
import com.axportal.user.dto.UserContextResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final UserContextAssembler userContextAssembler;
    private final SecurityContextRepository securityContextRepository;

    /**
     * AUTH01. 현재 로그인 방식과 CSRF 토큰을 알려준다.
     * 프론트는 이 응답으로 로그인 화면을 고르고, 받은 토큰을
     * 이후 POST 요청의 X-CSRF-Token 헤더에 넣는다.
     */
    @GetMapping("/auth/config")
    public AuthConfigResponse config(CsrfToken csrfToken) {
        return authService.config(csrfToken.getToken());
    }

    /**
     * AUTH11. 이메일 + 이름으로 사전등록 정보를 확인하고 세션을 만든다.
     */
    @PostMapping("/auth/login")
    public UserContextResponse login(@Valid @RequestBody LoginRequest request,
                                     HttpServletRequest httpRequest,
                                     HttpServletResponse httpResponse) {
        User user = authService.login(request);
        authenticate(user, httpRequest, httpResponse);
        return userContextAssembler.assemble(user);
    }

    /** AUTH05. 세션을 폐기한다. */
    @PostMapping("/auth/logout")
    public ResponseEntity<Void> logout(HttpServletRequest httpRequest) {
        HttpSession session = httpRequest.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
        return ResponseEntity.noContent().build();
    }

    /** AUTH06. 로그인한 사용자의 정보와 역할·범위를 돌려준다. */
    @GetMapping("/me")
    public UserContextResponse me(@AuthenticationPrincipal UserPrincipal principal) {
        return userContextAssembler.assemble(principal.userId());
    }

    /**
     * 인증 정보를 만들어 세션에 저장한다.
     * Spring Security 6부터는 SecurityContextHolder 에 넣는 것만으로는
     * 세션에 남지 않아, saveContext 를 직접 불러야 다음 요청에서 로그인이 유지된다.
     */
    private void authenticate(User user, HttpServletRequest request, HttpServletResponse response) {
        // 로그인 직전 세션을 버리고 새로 만든다 (세션 고정 공격 방지)
        HttpSession existing = request.getSession(false);
        if (existing != null) {
            existing.invalidate();
        }
        request.getSession(true);

        UserPrincipal principal = new UserPrincipal(user.getId(), user.getEmail());
        Authentication authentication = new UsernamePasswordAuthenticationToken(
                principal,
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getStatus().name())));

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);

        securityContextRepository.saveContext(context, request, response);
    }
}