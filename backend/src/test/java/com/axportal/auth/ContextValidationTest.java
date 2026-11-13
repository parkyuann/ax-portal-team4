package com.axportal.auth;

import com.axportal.auth.dto.ContextRequest;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.lookup.BusinessRepository;
import com.axportal.lookup.domain.Business;
import com.axportal.user.UserRoleRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * AUTH07의 사업·역할 짝 검사.
 *
 * 픽스처에 사업이 하나뿐이라 "다른 사업의 역할" 상황을 만들 수 없다.
 * 사업을 하나 더 넣으면 기존 목록 테스트의 기대값이 흔들려, 검증 규칙만 떼어 본다.
 */
@ExtendWith(MockitoExtension.class)
class ContextValidationTest {

    private static final Long USER_ID = 1L;
    private static final Long BIZ_A = 10L;
    private static final Long BIZ_B = 20L;

    @Mock BusinessRepository businessRepository;
    @Mock UserRoleRepository userRoleRepository;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(null, null, null, businessRepository, userRoleRepository);
    }

    private void accessibleBusinesses(Long... ids) {
        List<Business> businesses = java.util.Arrays.stream(ids)
                .map(id -> {
                    Business business = mock(Business.class);
                    given(business.getId()).willReturn(id);
                    return business;
                })
                .toList();
        given(businessRepository.findAccessibleByUserId(USER_ID)).willReturn(businesses);
    }

    private void roles(UserRoleRepository.RoleBusiness... rows) {
        given(userRoleRepository.findRoleBusinessIds(USER_ID)).willReturn(List.of(rows));
    }

    @Test
    @DisplayName("고른 사업과 역할의 사업이 다르면 422다")
    void 사업과_역할이_어긋나면_거부한다() {
        // 역할이 어느 사업 소속인지는 roles에서 온다. 사업 목록에는 고를 것만 있으면 된다
        accessibleBusinesses(BIZ_A);
        roles(new Row(7L, BIZ_B));

        assertThatThrownBy(() -> authService.validateContext(USER_ID,
                new ContextRequest(String.valueOf(BIZ_A), "7")))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    @DisplayName("GLOBAL 역할은 어느 사업에서나 쓸 수 있다")
    void 전역_역할은_사업을_가리지_않는다() {
        accessibleBusinesses(BIZ_A, BIZ_B);
        // 관리자 역할이라 속한 사업이 없다
        roles(new Row(1L, null));

        ActiveContext context = authService.validateContext(USER_ID,
                new ContextRequest(String.valueOf(BIZ_B), "1"));

        assertThat(context.businessId()).isEqualTo(BIZ_B);
        assertThat(context.roleAssignmentId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("내 역할이 아니면 403이다")
    void 남의_역할은_거부한다() {
        accessibleBusinesses(BIZ_A);
        roles(new Row(7L, BIZ_A));

        assertThatThrownBy(() -> authService.validateContext(USER_ID,
                new ContextRequest(String.valueOf(BIZ_A), "99")))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    @DisplayName("접근할 수 없는 사업이면 403이다")
    void 접근할_수_없는_사업은_거부한다() {
        accessibleBusinesses(BIZ_A);

        assertThatThrownBy(() -> authService.validateContext(USER_ID,
                new ContextRequest(String.valueOf(BIZ_B), null)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    @DisplayName("역할을 보내지 않으면 역할 없이 본다")
    void 역할_없이도_전환된다() {
        accessibleBusinesses(BIZ_A);

        ActiveContext context = authService.validateContext(USER_ID,
                new ContextRequest(String.valueOf(BIZ_A), null));

        assertThat(context.businessId()).isEqualTo(BIZ_A);
        assertThat(context.roleAssignmentId()).isNull();
    }

    @Test
    @DisplayName("ID가 숫자가 아니면 422다")
    void 숫자가_아닌_아이디는_거부한다() {
        assertThatThrownBy(() -> authService.validateContext(USER_ID,
                new ContextRequest("abc", null)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    private record Row(Long roleId, Long businessId) implements UserRoleRepository.RoleBusiness {
        @Override
        public Long getRoleId() {
            return roleId;
        }

        @Override
        public Long getBusinessId() {
            return businessId;
        }
    }
}