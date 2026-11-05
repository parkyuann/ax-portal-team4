package com.axportal.user;

import com.axportal.common.audit.AuditLog;
import com.axportal.common.audit.AuditLogRepository;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.lookup.OrgUnitRepository;
import com.axportal.lookup.domain.OrgUnit;
import com.axportal.user.domain.SignupApplication;
import com.axportal.user.domain.User;
import com.axportal.user.domain.UserStatus;
import com.axportal.user.dto.ReapplyRequest;
import com.axportal.user.dto.SignupApplicationResponse;
import com.axportal.user.dto.OrgUnitItemsResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SignupApplicationService {

    private final SignupApplicationRepository applicationRepository;
    private final UserRepository userRepository;
    private final OrgUnitRepository orgUnitRepository;
    private final AuditLogRepository auditLogRepository;

    /**
     * AUTH08. 본인의 최신 가입 신청 한 건.
     * 승인이 끝난 사람은 가입 상태 화면을 볼 일이 없으므로 막는다.
     */
    @Transactional(readOnly = true)
    public SignupApplicationResponse getMyApplication(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));

        if (user.getStatus() != UserStatus.PENDING && user.getStatus() != UserStatus.REJECTED) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }

        SignupApplication application = applicationRepository
                .findFirstByUserIdOrderByAppliedAtDescIdDesc(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.APPLICATION_NOT_FOUND));

        return toResponse(application);
    }

    SignupApplicationResponse toResponse(SignupApplication application) {
        SignupApplicationResponse.OrgUnitRef orgUnit = null;
        if (application.getOrgUnitId() != null) {
            OrgUnit found = orgUnitRepository.findById(application.getOrgUnitId()).orElse(null);
            if (found != null) {
                orgUnit = new SignupApplicationResponse.OrgUnitRef(
                        String.valueOf(found.getId()), found.getName());
            }
        }

        return new SignupApplicationResponse(
                application.getStatus(),
                orgUnit,
                application.getRequestedRole(),
                application.getAppliedAt(),
                application.getReviewedAt(),
                application.getRejectionReason(),
                application.getVersion());
    }

    /**
     * AUTH09. 재신청 때 고를 수 있는 조직 목록.
     * 운영이 끝난 조직(isPublic)은 새로 신청할 수 없으므로 뺀다.
     * 목록에 있다는 사실이 권한을 주지는 않으며, 재신청 때 다시 검사한다.
     */
    @Transactional(readOnly = true)
    public OrgUnitItemsResponse listSelectableOrgUnits(Long userId) {
        requireRejected(userId);

        List<OrgUnitItemsResponse.Item> items = orgUnitRepository
                .findByActiveTrueAndIsPublicFalseOrderByDisplayOrderAscIdAsc()
                .stream()
                .map(orgUnit -> new OrgUnitItemsResponse.Item(
                        String.valueOf(orgUnit.getId()), orgUnit.getName()))
                .toList();

        return new OrgUnitItemsResponse(items);
    }

    /**
     * AUTH10. 거절된 신청을 기준으로 다시 신청한다.
     * 기존 거절 기록은 지우지 않고 새 행을 넣어 이력을 남긴다.
     * 역할은 기존 신청의 ASSIGNEE 를 유지하며 다른 역할은 관리자가 부여한다.
     */
    @Transactional
    public SignupApplicationResponse reapply(Long userId, ReapplyRequest request) {
        User user = requireRejected(userId);

        SignupApplication latest = applicationRepository
                .findFirstByUserIdOrderByAppliedAtDescIdDesc(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.APPLICATION_NOT_FOUND));

        if (!latest.isRejected()) {
            throw new ApiException(ErrorCode.INVALID_APPLICATION_STATE);
        }
        if (latest.getVersion() != request.version()) {
            throw new ApiException(ErrorCode.VERSION_CONFLICT);
        }

        Long orgUnitId = parseId(request.orgUnitId());
        OrgUnit orgUnit = orgUnitRepository.findById(orgUnitId)
                .orElseThrow(() -> new ApiException(ErrorCode.VALIDATION_ERROR));
        // 목록에 없는 조직을 직접 넣는 것을 막는다
        if (!orgUnit.isActive() || orgUnit.isPublic()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }

        SignupApplication created = SignupApplication.createPending(userId, orgUnitId);
        try {
            // 대기 중 신청은 사람당 하나라는 부분 유니크 인덱스가 중복 클릭을 막는다
            applicationRepository.saveAndFlush(created);
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(ErrorCode.INVALID_APPLICATION_STATE);
        }

        user.reapply();

        auditLogRepository.save(
                AuditLog.of("USER_REAPPLY", "USER", String.valueOf(userId), userId));

        return toResponse(created);
    }

    /** 거절 상태의 본인만 쓸 수 있는 경로에서 쓴다. */
    private User requireRejected(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));

        if (user.isInactive()) {
            throw new ApiException(ErrorCode.USER_INACTIVE);
        }
        if (user.getStatus() != UserStatus.REJECTED) {
            throw new ApiException(ErrorCode.INVALID_APPLICATION_STATE);
        }
        return user;
    }

    private Long parseId(String value) {
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }
    }
}