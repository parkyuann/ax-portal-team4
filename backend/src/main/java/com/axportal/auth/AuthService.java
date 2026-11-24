package com.axportal.auth;

import com.axportal.auth.dto.AuthConfigResponse;
import com.axportal.auth.dto.ContextRequest;
import com.axportal.auth.dto.LoginRequest;
import com.axportal.common.audit.AuditLog;
import com.axportal.common.audit.AuditLogRepository;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.lookup.BusinessRepository;
import com.axportal.lookup.domain.Business;
import com.axportal.user.SignupApplicationRepository;
import com.axportal.user.UserRepository;
import com.axportal.user.UserRoleRepository;
import com.axportal.user.domain.AuthProviderType;
import com.axportal.user.domain.SignupApplication;
import com.axportal.user.domain.SignupApplicationStatus;
import com.axportal.user.domain.User;
import com.axportal.user.domain.UserStatus;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final SignupApplicationRepository applicationRepository;
    private final AuditLogRepository auditLogRepository;
    private final BusinessRepository businessRepository;
    private final UserRoleRepository userRoleRepository;

    @Value("${app.auth.mode}")
    private String configuredMode;
    private AuthMode mode;

    /**
     * AUTH_MODE를 기동 시 한 번 검사한다(#70). 잘못된 값이면 빈 생성이 실패해 서버가 뜨지 않는다.
     * 요청마다 검사하면 서버는 healthy로 뜨고 로그인 때마다 500이 나서, 운영 담당이 설정 오류를 늦게 안다.
     */
    @PostConstruct
    void checkMode() {
        try {
            mode = AuthMode.valueOf(configuredMode.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "AUTH_MODE는 demo 또는 google이어야 합니다: '" + configuredMode + "'", e);
        }
    }

    public AuthMode mode() {
        return mode;
    }

    public AuthConfigResponse config(String csrfToken) {
        return new AuthConfigResponse(mode().name(), csrfToken);
    }


    /**
     * AUTH11 데모 로그인.
     * 사전등록 정보와 대조만 하고 계정을 새로 만들지 않는다.
     * 일치하는 정보가 없으면 401 EMPLOYEE_NOT_FOUND.
     *
     * 명세 0.7.0: 최초 로그인에서 가입 승인 요청을 자동 생성한다.
     * 데모에서는 users 테이블이 사전등록 명부를 겸하므로 계정은 이미 있고 신청 행만 만든다.
     * 그래서 "로그인 전"과 "승인 대기"는 users.status가 아니라 신청 행의 유무로 갈린다.
     *   PENDING + 신청 없음   사전등록만 된 상태
     *   PENDING + 신청 있음   승인 대기 상태
     */
    @Transactional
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

        // 거절된 사람의 재신청은 AUTH10으로만 받는다. 로그인으로 되살리지 않는다
        if (user.getStatus() == UserStatus.PENDING) {
            ensureApplication(user);
        }
        return user;
    }

    /**
     * AUTH07. 고른 사업·역할이 본인 것인지 본다. 저장은 호출한 쪽이 한다.
     *
     * 403과 422를 나누는 기준은 "네 것이냐"와 "조합이 맞느냐"다.
     * 접근할 수 없는 사업이나 남의 역할은 403, 둘 다 본인 것인데 역할이 그 사업
     * 소속이 아니면 422다.
     *
     * 없는 ID에도 403을 준다. 404로 답하면 어떤 ID가 존재하는지 흘린다.
     */
    @Transactional(readOnly = true)
    public ActiveContext validateContext(Long userId, ContextRequest request) {
        Long businessId = parseId(request.businessId(), "businessId");

        boolean accessible = businessRepository.findAccessibleByUserId(userId).stream()
                .map(Business::getId)
                .anyMatch(businessId::equals);
        if (!accessible) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }

        // 역할 없이 보기. 소속 때문에 접근은 되지만 역할이 없는 사업이 있다
        if (request.roleAssignmentId() == null) {
            return new ActiveContext(businessId, null);
        }

        Long roleAssignmentId = parseId(request.roleAssignmentId(), "roleAssignmentId");
        Map<Long, Long> businessByRole = businessByRole(userId);
        if (!businessByRole.containsKey(roleAssignmentId)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }

        Long roleBusinessId = businessByRole.get(roleAssignmentId);
        // GLOBAL 역할은 사업에 묶이지 않아 어느 사업에서나 쓸 수 있다
        if (roleBusinessId != null && !roleBusinessId.equals(businessId)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                    new ApiException.FieldError("roleAssignmentId", "BUSINESS_MISMATCH",
                            "선택한 사업의 역할이 아닙니다.")));
        }
        return new ActiveContext(businessId, roleAssignmentId);
    }

    /**
     * 대기 중 신청이 없으면 만든다. 로그인마다 불리므로 이미 있으면 아무것도 하지 않는다.
     * 조직은 사전등록 정보에서 복사하고, 승인자는 그 값을 확인만 한다.
     * 사전등록에 소속이 없으면 null로 들어가며 그 경우 관리자만 승인할 수 있다.
     * 배정 영역은 user_areas에 이미 있어 신청 행에 따로 담지 않는다.
     */
    private void ensureApplication(User user) {
        boolean exists = applicationRepository
                .findByUserIdAndStatus(user.getId(), SignupApplicationStatus.PENDING)
                .isPresent();
        if (exists) {
            return;
        }

        try {
            // 대기 중 신청은 사람당 하나라는 부분 유니크 인덱스가 동시 로그인을 막는다
            applicationRepository.saveAndFlush(
                    SignupApplication.createPending(user.getId(), user.getOrgUnitId()));
            // 명세 AUTH11: 최초 진입에 신청과 감사 로그를 함께 남긴다.
            // 본인이 로그인해 만든 신청이라 행위자와 대상이 같다
            auditLogRepository.save(AuditLog.of(
                    null, "USER_SIGNUP", "USER", String.valueOf(user.getId()), user.getId()));
        } catch (DataIntegrityViolationException e) {
            // 다른 요청이 먼저 만들었다. 로그인은 그대로 진행한다
        }
    }

    /** GLOBAL 역할은 값이 null이라 Collectors.toMap을 쓰지 못한다. */
    private Map<Long, Long> businessByRole(Long userId) {
        Map<Long, Long> byRole = new HashMap<>();
        for (UserRoleRepository.RoleBusiness row : userRoleRepository.findRoleBusinessIds(userId)) {
            byRole.put(row.getRoleId(), row.getBusinessId());
        }
        return byRole;
    }

    private Long parseId(String value, String field) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                    new ApiException.FieldError(field, "INVALID", "형식을 확인해 주세요.")));
        }
    }
}