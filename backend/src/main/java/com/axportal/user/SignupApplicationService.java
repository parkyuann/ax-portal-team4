package com.axportal.user;

import com.axportal.common.audit.AuditLog;
import com.axportal.common.audit.AuditLogRepository;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.lookup.OrgUnitRepository;
import com.axportal.lookup.domain.OrgUnit;
import com.axportal.user.domain.SignupApplication;
import com.axportal.user.domain.User;
import com.axportal.user.domain.UserArea;
import com.axportal.user.domain.UserStatus;
import com.axportal.user.dto.ReapplyRequest;
import com.axportal.user.dto.SignupApplicationResponse;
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
    private final UserAreaRepository userAreaRepository;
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

        // 배정 영역은 사전등록 시점부터 user_areas에 있다.
        // 승인 전에는 배정 예정, 승인 뒤에는 담당 영역으로 같은 행을 쓴다
        List<String> areaIds = userAreaRepository.findByUserId(application.getUserId()).stream()
                .map(UserArea::getAreaId)
                .sorted()
                .map(String::valueOf)
                .toList();

        return new SignupApplicationResponse(
                application.getStatus(),
                orgUnit,
                areaIds,
                application.getRequestedRole(),
                application.getAppliedAt(),
                application.getReviewedAt(),
                application.getRejectionReason(),
                application.getVersion());
    }

    /**
     * AUTH10. 거절된 신청을 기준으로 다시 신청한다.
     * 기존 거절 기록은 지우지 않고 새 행을 넣어 이력을 남긴다.
     *
     * 조직과 영역은 사전등록에서 온 배정 사실이라 신청자가 고르지 않는다.
     * 재신청은 같은 내용으로 다시 검토해 달라는 요청이고, 소속이 잘못됐다면
     * 인사·관리자가 사전등록을 고쳐야 한다. 그래서 AUTH09 조직 선택 목록을 폐기했다.
     * 역할은 기존 신청의 ASSIGNEE를 유지하며 다른 역할은 관리자가 부여한다.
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

        // 사전등록이 알려준 현재 소속으로 다시 신청한다.
        // 인사에서 조직이 바뀌었으면 바뀐 값이 그대로 반영된다.
        // 소속이 비어 있어도 신청은 받는다. 그 경우 관리자가 처리한다
        SignupApplication created =
                SignupApplication.createPending(userId, user.getOrgUnitId());
        try {
            // 대기 중 신청은 사람당 하나라는 부분 유니크 인덱스가 중복 클릭을 막는다
            applicationRepository.saveAndFlush(created);
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(ErrorCode.INVALID_APPLICATION_STATE);
        }

        user.reapply();

        auditLogRepository.save(
                AuditLog.of(null, "USER_REAPPLY", "USER", String.valueOf(userId), userId));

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
}