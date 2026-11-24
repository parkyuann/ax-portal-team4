package com.axportal.integration;

import com.axportal.common.dto.PageResponse;
import com.axportal.common.security.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** OPS06~08 서비스 토큰 관리. 관리자 + CSRF(세션 API라 Spring Security가 검사한다). */
@RestController
@RequestMapping("/api/admin/api-clients")
@RequiredArgsConstructor
public class ApiClientController {

    private final ApiClientService apiClientService;

    @GetMapping
    public PageResponse<ApiClientService.ApiClientResponse> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return apiClientService.list(principal.userId(), page, size);
    }

    /** 원문 토큰이 든 응답이라 브라우저·프록시가 저장하지 않게 한다(명세 OPS07 no-store). */
    @PostMapping
    public ResponseEntity<ApiClientService.IssuedToken> issue(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ApiClientWriteRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(apiClientService.issue(principal.userId(), request));
    }

    @DeleteMapping("/{clientId}")
    public ResponseEntity<Void> revoke(@AuthenticationPrincipal UserPrincipal principal,
                                       @PathVariable String clientId) {
        apiClientService.revoke(principal.userId(), clientId);
        return ResponseEntity.noContent().build();
    }
}
