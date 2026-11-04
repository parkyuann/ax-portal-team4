package com.axportal.auth;

import com.axportal.auth.dto.AuthConfigResponse;
import com.axportal.auth.dto.LoginRequest;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.user.UserRepository;
import com.axportal.user.domain.AuthProviderType;
import com.axportal.user.domain.User;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;

    @Value("${app.auth.mode}")
    private String configuredMode;

    public AuthMode mode() {
        return AuthMode.valueOf(configuredMode.trim().toUpperCase());
    }

    public AuthConfigResponse config(String csrfToken) {
        return new AuthConfigResponse(mode().name(), csrfToken);
    }


    /**
     * AUTH11 데모 로그인.
     * 사전등록 정보와 대조만 하고 계정을 새로 만들지 않는다.
     * 일치하는 정보가 없으면 401 EMPLOYEE_NOT_FOUND.
     */
    @Transactional(readOnly = true)
    public User login(LoginRequest request) {
        if (mode() != AuthMode.DEMO) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }

        String email = request.email().trim().toLowerCase();
        String name = request.name().trim();

        // TODO 사전등록 인사 DB 대조로 교체한다.
        //      지금은 시드로 미리 넣어둔 포털 계정을 사전등록 정보로 본다.
        User user = userRepository
                .findByProviderAndProviderId(AuthProviderType.TEST, email)
                .orElseThrow(() -> new ApiException(ErrorCode.EMPLOYEE_NOT_FOUND));

        if (!user.getName().equals(name)) {
            throw new ApiException(ErrorCode.EMPLOYEE_NOT_FOUND);
        }
        if (user.isInactive()) {
            throw new ApiException(ErrorCode.USER_INACTIVE);
        }
        return user;
    }
}