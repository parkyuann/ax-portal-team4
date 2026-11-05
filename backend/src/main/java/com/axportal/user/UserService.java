package com.axportal.user;

import com.axportal.auth.UserContextAssembler;
import com.axportal.common.audit.AuditLog;
import com.axportal.common.audit.AuditLogRepository;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.user.domain.*;
import com.axportal.user.dto.*;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final UserAreaRepository userAreaRepository;
    private final AuditLogRepository auditLogRepository;
    private final UserContextAssembler userContextAssembler;
    private final SignupApplicationRepository applicationRepository;
    private final SignupApplicationService signupApplicationService;

    /**
     * USR03 승인. 상태를 ACTIVE로 올리고 소속 조직·담당 영역·역할을 지정한다.
     * 전부 한 트랜잭션에서 처리한다.
     */
    @Transactional
    public UserResponse approve(Long actorId, String targetUserId, UserApproveRequest request) {
        User target = userRepository.findById(parseId(targetUserId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));

        if (target.getStatus() == UserStatus.ACTIVE) {
            throw new ApiException(ErrorCode.ALREADY_APPROVED);
        }
        if (target.getStatus() != UserStatus.PENDING) {
            throw new ApiException(ErrorCode.INVALID_USER_STATE);
        }
        if (target.getVersion() != request.version()) {
            throw new ApiException(ErrorCode.VERSION_CONFLICT);
        }


        Long orgUnitId = toId(request.orgUnitId());
        List<Long> areaIds = request.areaIds().stream().map(this::parseId).toList();
        List<UserRole> actorRoles = userRoleRepository.findByUserId(actorId);

        // 신청서에 적힌 조직과 승인 요청의 조직이 같아야 한다.
        // 승인자가 조직을 고르는 게 아니라 신청 내용을 확인하는 구조로 만든다
        SignupApplication application = applicationRepository
                .findByUserIdAndStatus(target.getId(), SignupApplicationStatus.PENDING)
                .orElseThrow(() -> new ApiException(ErrorCode.APPLICATION_NOT_FOUND));

        if (!Objects.equals(application.getOrgUnitId(), orgUnitId)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }


        validateApprover(actorRoles, orgUnitId, areaIds);
        validateRoles(actorRoles, request.roles(), orgUnitId);

        target.approve(orgUnitId);

        // 담당 영역과 역할은 통채로 교체한다
        userAreaRepository.deleteByUserId(target.getId());
        userAreaRepository.flush();
        userAreaRepository.saveAll(areaIds.stream()
                .map(areaId -> UserArea.of(target.getId(), areaId))
                .toList());

        userRoleRepository.deleteByUserId(target.getId());
        userRoleRepository.flush();
        userRoleRepository.saveAll(request.roles().stream()
                .map(input -> UserRole.of(target.getId(), input.role(), input.scopeType(),
                        toId(input.scopeId())))
                .toList());

        auditLogRepository.save(
                AuditLog.of("USER_APPROVE", "USER", String.valueOf(target.getId()), actorId));

        return userContextAssembler.toUserResponse(target);
    }

    /**
     * USR05 거절. PENDING 신청만 REJECTED로 보낸다.
     * 신청 기록은 지우지 않고 처리 시각·처리자·사유를 채워 이력으로 남긴다.
     */
    @Transactional
    public SignupApplicationResponse reject(Long actorId, String targetUserId,
                                            UserRejectRequest request) {
        User target = userRepository.findById(parseId(targetUserId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));

        // 승인된 사람의 신청도 PENDING으로 남으므로 사용자 상태를 먼저 본다
        if (target.getStatus() != UserStatus.PENDING) {
            throw new ApiException(ErrorCode.INVALID_USER_STATE);
        }

        SignupApplication application = applicationRepository
                .findByUserIdAndStatus(target.getId(), SignupApplicationStatus.PENDING)
                .orElseThrow(() -> new ApiException(ErrorCode.APPLICATION_NOT_FOUND));

        if (application.getVersion() != request.version()) {
            throw new ApiException(ErrorCode.VERSION_CONFLICT);
        }

        List<UserRole> actorRoles = userRoleRepository.findByUserId(actorId);
        validateRejecter(actorRoles, application.getOrgUnitId());

        application.reject(actorId, request.reason().trim());
        target.reject();
        // 응답에 담을 version을 올리려면 여기서 한번 더 밀어 넣어야 한다
        applicationRepository.saveAndFlush(application);

        auditLogRepository.save(
                AuditLog.of("USER_REJECT", "USER", String.valueOf(target.getId()), actorId));

        return signupApplicationService.toResponse(application);
    }

    /**
     * 거절할 수 있는 사람인지 본다.
     * 신청에는 조직만 적혀 있고 영역 정보가 없어, 영역 리더는 범위를 판단할 수 없다.
     * 그래서 관리자와 해당 조직의 리더만 허용한다.
     */
    private void validateRejecter(List<UserRole> actorRoles, Long orgUnitId) {
        if (isAdmin(actorRoles)) {
            return;
        }

        boolean orgLeader = actorRoles.stream()
                .anyMatch(role -> role.getRole() == Role.LEADER
                        && role.getScopeType() == ScopeType.ORG_UNIT
                        && role.scopeId().equals(orgUnitId));

        if (!orgLeader) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
    }

    /**
     * 승인자가 이 대상을 승인할 수 있는지 본다.
     * 관리자는 전부, 조직 리더는 자기 조직의 신청만,
     * 영역 리더는 요청한 영역이 모두 자기 영역 안에 있을 때만 승인한다.
     */
    private void validateApprover(List<UserRole> actorRoles, Long orgUnitId, List<Long> areaIds) {
        if (isAdmin(actorRoles)) {
            return;
        }

        boolean orgLeader = actorRoles.stream()
                .anyMatch(role -> role.getRole() == Role.LEADER
                        && role.getScopeType() == ScopeType.ORG_UNIT
                        && role.scopeId().equals(orgUnitId));

        // 자기 영역을 하나만 끼워 넣고 남의 영역까지 배정하는 것을 막기 위해
        // 요청한 영역 전부가 자기 범위 안에 있어야 한다
        Set<Long> myAreas = actorRoles.stream()
                .filter(role -> role.getRole() == Role.LEADER
                        && role.getScopeType() == ScopeType.AREA)
                .map(UserRole::scopeId)
                .collect(Collectors.toSet());
        boolean areaLeader = !myAreas.isEmpty()
                && !areaIds.isEmpty()
                && myAreas.containsAll(areaIds);

        if (!orgLeader && !areaLeader) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
    }

    /**
     * 부여하려는 역할이 타당한지 본다.
     * 리더는 담당자만 줄 수 있고, 담당자의 범위는 소속 조직과 같아야 한다.
     */
    private void validateRoles(List<UserRole> actorRoles,
                               List<RoleAssignmentInput> inputs,
                               Long orgUnitId) {
        boolean admin = isAdmin(actorRoles);
        for (RoleAssignmentInput input : inputs) {
            validateScopePair(input);

            // 리더가 상대에게 자기보다 높은 역할을 주지 못하게 막는다
            if (!admin && input.role() != Role.ASSIGNEE) {
                throw new ApiException(ErrorCode.FORBIDDEN);
            }

            // 소속은 조직 2로 적어 승인자 검사를 통과한 뒤
            // 역할 범위만 조직 1로 적어 권한을 넓히는 우회를 막는다
            if (input.role() == Role.ASSIGNEE
                    && !Objects.equals(toId(input.scopeId()), orgUnitId)) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR);
            }
        }
    }

    /** 명세 15절의 역할·범위 조합 규칙. DB CHECK 제약과 같은 내용이다. */
    private void validateScopePair(RoleAssignmentInput input) {
        boolean valid = switch (input.role()) {
            case ADMIN -> input.scopeType() == ScopeType.GLOBAL && input.scopeId() == null;
            case LEADER -> (input.scopeType() == ScopeType.ORG_UNIT
                    || input.scopeType() == ScopeType.AREA) && input.scopeId() != null;
            case ASSIGNEE -> input.scopeType() == ScopeType.ORG_UNIT && input.scopeId() != null;
            // VIEWER 는 명세에 범위 규칙이 없어 이번 범위에서 제외한다
            case VIEWER -> false;
        };
        if (!valid) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }
    }

    private boolean isAdmin(List<UserRole> roles) {
        return roles.stream().anyMatch(role -> role.getRole() == Role.ADMIN
                && role.getScopeType() == ScopeType.GLOBAL);
    }

    private Long parseId(String value) {
        Long id = toId(value);
        if (id == null) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }
        return id;
    }

    private Long toId(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }
    }
}