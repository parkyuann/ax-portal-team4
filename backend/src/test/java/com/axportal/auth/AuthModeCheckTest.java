package com.axportal.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * #70: AUTH_MODE 기동 시 검사.
 * 검사 자체는 DB가 필요 없어 Spring 컨텍스트 없이 확인한다.
 */
class AuthModeCheckTest {

    private AuthService withMode(String value) {
        // 저장소는 검사에 쓰이지 않아 null로 둔다
        AuthService service = new AuthService(null, null, null,null,null);
        ReflectionTestUtils.setField(service, "configuredMode", value);
        return service;
    }

    @Test
    @DisplayName("AUTH_MODE=demo는 통과한다")
    void demo는_통과한다() {
        AuthService service = withMode("demo");
        service.checkMode();
        assertThat(service.mode()).isEqualTo(AuthMode.DEMO);
    }

    @Test
    @DisplayName("앞뒤 공백과 대소문자는 무시한다")
    void 앞뒤_공백과_대소문자는_무시한다() {
        AuthService service = withMode(" Google ");
        service.checkMode();
        assertThat(service.mode()).isEqualTo(AuthMode.GOOGLE);
    }

    @Test
    @DisplayName("없는 값이면 허용 값을 알려 주며 기동을 실패시킨다")
    void 없는_값이면_허용_값을_알려주며_실패한다() {
        AuthService service = withMode("test");
        assertThatThrownBy(service::checkMode)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("demo")
                .hasMessageContaining("google")
                .hasMessageContaining("'test'");
    }
}
