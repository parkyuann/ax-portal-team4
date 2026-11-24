package com.axportal.user;

import com.axportal.auth.UserContextAssembler;
import com.axportal.common.audit.AuditLog;
import com.axportal.common.audit.AuditLogRepository;
import com.axportal.common.dto.PageResponse;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.AdminGuard;
import com.axportal.user.domain.*;
import com.axportal.user.dto.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final UserAreaRepository userAreaRepository;
    private final AuditLogRepository auditLogRepository;
    private final AdminGuard adminGuard;
    private final UserContextAssembler userContextAssembler;
    private final SignupApplicationRepository applicationRepository;
    private final SignupApplicationService signupApplicationService;

    /** 명세 1.1 query 제안값. size 는 최대 100 이다. */
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_Q_LENGTH = 200;
    /** 빈 목록을 IN 에 넣을 수 없어 채우는 값. 실제 id 와 겹치지 않는다. */
    private static final long NO_MATCH = -1L;

    /**
     * USR01 사용자 목록. 관리자 화면과 리더 승인 화면이 함께 쓴다.
     *
     * 조회 범위를 가입 처리 범위와 같게 맞춘다. 목록에 보이는 사람은 내가 승인·거절할
     * 수 있는 사람이라, 화면에 떠 있는데 누르면 403 이 나는 일이 없다.
     *   관리자      전체
     *   조직 리더   내가 리더인 조직의 사용자
     *   영역 리더   내 소속 조직이면서 배정 영역이 모두 내 담당인 사용자
     *
     * 범위 밖 orgUnitId·areaId 는 403 이 아니라 빈 목록이다. 남의 조직이 있는지
     * 없는지를 응답 코드로 알 수 없게 한다.
     */
    @Transactional(readOnly = true)
    public PageResponse<UserResponse> search(Long actorId, UserSearchQuery query,
                                             int page, int size) {
        // 쿼리 파라미터 문제는 명세 1.3 에 따라 400 INVALID_QUERY 다.
        // 본문 문제의 422 와 구별한다
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }

        User actor = userRepository.findById(actorId)
                .orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN));
        List<UserRole> actorRoles = userRoleRepository.findByUserId(actorId);

        boolean admin = adminGuard.isGlobalAdmin(actorId);
        List<Long> myOrgUnits = scopeIds(actorRoles, ScopeType.ORG_UNIT);
        List<Long> myAreas = scopeIds(actorRoles, ScopeType.AREA);

        // 관리자도 범위 리더도 아니면 목록 자체를 볼 수 없다
        if (!admin && myOrgUnits.isEmpty() && myAreas.isEmpty()) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }

        Page<User> found = userRepository.search(
                admin,
                orNoMatch(myOrgUnits),
                actor.getOrgUnitId(),
                orNoMatch(myAreas),
                query.status() == null ? null : query.status().name(),
                toId(query.orgUnitId()),
                toId(query.areaId()),
                normalizeKeyword(query.q()),
                PageRequest.of(page - 1, size));

        return PageResponse.of(found,
                userContextAssembler.toUserResponses(found.getContent()));
    }

    /** 리더로 가진 범위의 식별자. 담당자 역할은 범위를 주지 않으므로 뺀다. */
    private List<Long> scopeIds(List<UserRole> actorRoles, ScopeType scopeType) {
        return actorRoles.stream()
                .filter(role -> role.getRole() == Role.LEADER
                        && role.getScopeType() == scopeType)
                .map(UserRole::scopeId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    private List<Long> orNoMatch(List<Long> ids) {
        if (!ids.isEmpty()) {
            return ids;
        }
        List<Long> fallback = new ArrayList<>(1);
        fallback.add(NO_MATCH);
        return fallback;
    }

    /** 공백만 있는 검색어는 조건으로 치지 않는다. */
    private String normalizeKeyword(String q) {
        if (q == null) {
            return null;
        }
        String trimmed = q.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_Q_LENGTH) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        return trimmed;
    }

    /**
     * USR02 사용자 상세. 목록과 같은 범위로 검사한다.
     *
     * 목록에 안 나온다고 끝이 아니다. id를 직접 호출하는 경로도 막아야 한다.
     * 범위 밖은 403이 아니라 404다. 403을 주면 그 id가 존재한다는 사실이 드러나,
     * 번호를 올려가며 찔러 보는 것만으로 사용자 수와 id 범위를 알 수 있다.
     * USR01이 범위 밖 조건에 빈 목록을 주는 것과 같은 이유다.
     */
    @Transactional(readOnly = true)
    public UserResponse get(Long actorId, String targetUserId) {
        User target = userRepository.findById(parseId(targetUserId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        User actor = userRepository.findById(actorId)
                .orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN));
        List<UserRole> actorRoles = userRoleRepository.findByUserId(actorId);

        if (!isVisible(adminGuard.isGlobalAdmin(actorId), actor, actorRoles, target)) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        return userContextAssembler.toUserResponse(target);
    }

    /**
     * 이 사용자를 열람할 수 있는지. USR01 쿼리의 범위 조건과 같은 규칙이다.
     * 한쪽만 고치면 목록에는 보이는데 상세는 404가 되므로 함께 고쳐야 한다.
     */
    private boolean isVisible(boolean admin, User actor, List<UserRole> actorRoles,
                              User target) {
        if (admin) {
            return true;
        }
        if (target.getOrgUnitId() != null
                && isOrgLeaderOf(actorRoles, target.getOrgUnitId())) {
            return true;
        }

        if (actor.getOrgUnitId() == null
                || !actor.getOrgUnitId().equals(target.getOrgUnitId())) {
            return false;
        }

        Set<Long> targetAreas = assignedAreas(target.getId());
        Set<Long> myAreas = Set.copyOf(scopeIds(actorRoles, ScopeType.AREA));
        return !myAreas.isEmpty() && !targetAreas.isEmpty()
                && myAreas.containsAll(targetAreas);
    }

    /**
     * USR03 승인. 상태를 ACTIVE로 올리고 역할을 지정한다.
     * 전부 한 트랜잭션에서 처리한다.
     *
     * 조직과 영역은 사전등록에서 온 배정 사실이므로 승인자가 고르지 않는다.
     * 요청의 orgUnitId·areaIds는 확인용이며 신청 값과 달라지면 거부한다.
     */
    @Transactional
    public UserResponse approve(Long actorId, String targetUserId, UserApproveRequest request) {
        User target = userRepository.findById(parseId(targetUserId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        User actor = userRepository.findById(actorId)
                .orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN));

        Long orgUnitId = toId(request.orgUnitId());
        Set<Long> requestedAreas = request.areaIds().stream()
                .map(this::parseId)
                .collect(Collectors.toSet());
        List<UserRole> actorRoles = userRoleRepository.findByUserId(actorId);

        // 권한을 상태·버전보다 먼저 본다.
        // 뒤에 두면 권한 없는 사람이 응답 코드로 남의 승인 상태를 알아낼 수 있다.
        // 판정 기준은 신청에 적힌 조직이다. 요청 값으로 판정하면 요청자가 고를 수 있어
        // 먼저 검사하는 의미가 없다. 상태를 가리지 않고 최신 신청을 읽어야
        // 이미 승인된 사용자도 ALREADY_APPROVED로 떨어진다
        Long scopeOrgUnitId = applicationRepository
                .findFirstByUserIdOrderByAppliedAtDescIdDesc(target.getId())
                .map(SignupApplication::getOrgUnitId)
                .orElse(target.getOrgUnitId());
        Set<Long> assignedAreas = assignedAreas(target.getId());
        boolean admin = adminGuard.isGlobalAdmin(actorId);
        requireSignupReviewer(admin, actorRoles, actor.getOrgUnitId(), scopeOrgUnitId,
                assignedAreas);

        if (target.getStatus() == UserStatus.ACTIVE) {
            throw new ApiException(ErrorCode.ALREADY_APPROVED);
        }
        if (target.getStatus() != UserStatus.PENDING) {
            throw new ApiException(ErrorCode.INVALID_USER_STATE);
        }
        if (target.getVersion() != request.version()) {
            throw new ApiException(ErrorCode.VERSION_CONFLICT);
        }

        SignupApplication application = applicationRepository
                .findByUserIdAndStatus(target.getId(), SignupApplicationStatus.PENDING)
                .orElseThrow(() -> new ApiException(ErrorCode.APPLICATION_NOT_FOUND));

        // 승인자가 조직·영역을 고르는 게 아니라 신청 내용을 확인하는 구조로 만든다.
        // 값이 다르면 화면이 오래된 정보를 보고 있다는 뜻이라 거부한다
        if (!Objects.equals(application.getOrgUnitId(), orgUnitId)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }
        if (!assignedAreas.equals(requestedAreas)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }

        validateRoles(admin, actorRoles, request.roles(), orgUnitId);

        target.approve(orgUnitId);

        // 담당 영역은 사전등록 시점부터 user_areas에 있다. 승인은 그 배정을 확정할 뿐이라
        // 행을 다시 쓰지 않는다. 역할만 통채로 교체한다
        userRoleRepository.deleteByUserId(target.getId());
        userRoleRepository.flush();
        userRoleRepository.saveAll(request.roles().stream()
                .map(input -> UserRole.of(target.getId(), input.role(), input.scopeType(),
                        toId(input.scopeId())))
                .toList());

        auditLogRepository.save(
                AuditLog.of(null, "USER_APPROVE", "USER", String.valueOf(target.getId()), actorId));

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
        User actor = userRepository.findById(actorId)
                .orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN));

        List<UserRole> actorRoles = userRoleRepository.findByUserId(actorId);

        // 승인과 같은 이유로 권한을 상태·버전보다 먼저 본다
        Long scopeOrgUnitId = applicationRepository
                .findFirstByUserIdOrderByAppliedAtDescIdDesc(target.getId())
                .map(SignupApplication::getOrgUnitId)
                .orElse(target.getOrgUnitId());
        requireSignupReviewer(adminGuard.isGlobalAdmin(actorId), actorRoles,
                actor.getOrgUnitId(), scopeOrgUnitId, assignedAreas(target.getId()));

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

        application.reject(actorId, request.reason().trim());
        target.reject();
        // 응답에 담을 version을 올리려면 여기서 한번 더 밀어 넣어야 한다
        applicationRepository.saveAndFlush(application);

        auditLogRepository.save(
                AuditLog.of(null, "USER_REJECT", "USER", String.valueOf(target.getId()), actorId));

        return signupApplicationService.toResponse(application);
    }

    /**
     * USR04 관리자의 사용자 수정. 승인된 사용자의 상태·소속·영역·역할을 고친다.
     *
     * 보내지 않은 필드는 그대로 둔다. orgUnitId만 "안 보냄"과 "null"이 다른 뜻이라
     * 요청 객체가 setter 호출 여부를 들고 있다.
     *
     * 세 가지를 막는다.
     *   PENDING·REJECTED를 ACTIVE로   승인(USR03)을 건너뛰는 뒷문이 된다
     *   자기 자신을 INACTIVE로        UserStatusFilter 때문에 스스로 잠긴다
     *   자기 ADMIN 역할 제거          마지막 관리자면 되돌릴 경로가 없어진다
     */
    @Transactional
    public UserResponse updateByAdmin(Long actorId, String targetUserId,
                                      AdminUserUpdateRequest request) {
        // 리더는 이 API를 쓸 수 없다(명세 USR04). 권한을 상태·버전보다 먼저 본다
        adminGuard.require(actorId);

        User target = userRepository.findById(parseId(targetUserId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        if (target.getVersion() != request.getVersion()) {
            throw new ApiException(ErrorCode.VERSION_CONFLICT);
        }

        boolean self = target.getId().equals(actorId);
        applyStatus(target, request.getStatus(), self);

        try {
            if (request.isOrgUnitIdPresent()) {
                target.changeOrgUnit(toId(request.getOrgUnitId()));
            }
            if (request.getAreaIds() != null) {
                replaceAreas(target.getId(), request.getAreaIds());
            }
            if (request.getRoles() != null) {
                replaceRoles(target.getId(), request.getRoles(), self);
            }
            // 역할·영역은 다른 테이블이라 그것만 고치면 users 행이 그대로다.
            // 행을 건드려야 @Version 이 올라 동시 수정이 409 로 걸린다
            target.markUpdated();
            userRepository.saveAndFlush(target);
        } catch (DataIntegrityViolationException e) {
            // 없는 조직·영역 id를 보낸 경우다. 어느 값이 문제인지는 제약 이름으로만
            // 알 수 있어 필드를 특정하지 않는다. 미리 존재를 확인하면 더 친절해진다
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }

        auditLogRepository.save(
                AuditLog.of(null, "USER_UPDATE", "USER", String.valueOf(target.getId()), actorId));

        return userContextAssembler.toUserResponse(target);
    }

    /**
     * 상태 변경. ACTIVE와 INACTIVE 사이만 오간다.
     * PENDING·REJECTED를 여기서 올리면 신청 기록도 역할 부여 검사도 남지 않는다.
     */
    private void applyStatus(User target, UserStatus status, boolean self) {
        if (status == null) {
            return;
        }
        if (status != UserStatus.ACTIVE && status != UserStatus.INACTIVE) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                    new ApiException.FieldError("status", "INVALID",
                            "ACTIVE 또는 INACTIVE만 지정할 수 있습니다.")));
        }
        if (!target.isActive() && !target.isInactive()) {
            throw new ApiException(ErrorCode.INVALID_USER_STATE);
        }
        // 스스로 잠그면 UserStatusFilter가 다음 요청부터 막아 되돌릴 수 없다
        if (self && status == UserStatus.INACTIVE) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                    new ApiException.FieldError("status", "SELF_DEACTIVATE",
                            "자신을 비활성으로 바꿀 수 없습니다.")));
        }
        if (status == UserStatus.ACTIVE) {
            target.activate();
        } else {
            target.deactivate();
        }
    }

    /** 담당 영역 통째 교체. 빈 목록이면 전부 해제된다. */
    private void replaceAreas(Long userId, List<String> areaIds) {
        userAreaRepository.deleteByUserId(userId);
        userAreaRepository.flush();
        userAreaRepository.saveAll(areaIds.stream()
                .map(this::parseId)
                .distinct()
                .map(areaId -> UserArea.of(userId, areaId))
                .toList());
        userAreaRepository.flush();
    }

    /**
     * 역할 통째 교체. 빈 목록이면 전부 해제된다.
     * 관리자가 부르는 API라 ADMIN 부여를 막지 않는다. 범위 조합은 승인과 같은 규칙이다.
     */
    private void replaceRoles(Long userId, List<RoleAssignmentInput> inputs, boolean self) {
        inputs.forEach(this::validateScopePair);

        // 관리자를 만드는 경로가 이 API뿐이라, 마지막 관리자가 스스로 떼면 막힌다
        if (self && inputs.stream().noneMatch(input -> input.role() == Role.ADMIN)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                    new ApiException.FieldError("roles", "SELF_ADMIN_REMOVAL",
                            "자신의 관리자 역할은 뺄 수 없습니다.")));
        }

        userRoleRepository.deleteByUserId(userId);
        userRoleRepository.flush();
        userRoleRepository.saveAll(inputs.stream()
                .map(input -> UserRole.of(userId, input.role(), input.scopeType(),
                        toId(input.scopeId())))
                .toList());
        userRoleRepository.flush();
    }

    /**
     * 가입 처리(승인·거절) 권한을 본다. 승인과 거절이 같은 범위를 쓴다.
     *
     * 관리자는 전부, 조직 리더는 자기 조직의 신청을, 영역 리더는 본인 소속 조직의
     * 신청 중 배정 영역이 모두 자기 담당 영역인 것만 처리한다.
     *
     * 영역은 사전등록에서 복사된 배정 사실이지 신청자나 승인자가 고르는 값이 아니다.
     * 그래서 영역 리더가 "이 신청이 내 영역 건인가"를 판정할 수 있다.
     * 사전등록에 영역이 없으면 판정 근거가 없어 관리자와 조직 리더만 처리한다.
     *
     * #65: 영역 리더도 자기 조직 단위에 신청한 사람만 처리할 수 있다.
     *      "자기 조직"은 영역 리더 본인의 소속 조직 단위로 해석했다.
     */
    private void requireSignupReviewer(boolean admin, List<UserRole> actorRoles,
                                       Long actorOrgUnitId, Long orgUnitId,
                                       Set<Long> assignedAreas) {
        if (admin) {
            return;
        }

        if (isOrgLeaderOf(actorRoles, orgUnitId)) {
            return;
        }

        // 조직 리더가 모르는 사이에 그 조직에 사람이 추가되는 것을 막는다
        if (actorOrgUnitId == null || !actorOrgUnitId.equals(orgUnitId)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }

        Set<Long> myAreas = actorRoles.stream()
                .filter(role -> role.getRole() == Role.LEADER
                        && role.getScopeType() == ScopeType.AREA)
                .map(UserRole::scopeId)
                .collect(Collectors.toSet());

        // 배정 영역 일부만 담당하는 리더가 그 사람을 처리하는 것을 막는다
        if (myAreas.isEmpty() || assignedAreas.isEmpty()
                || !myAreas.containsAll(assignedAreas)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
    }

    /** 사전등록에서 배정된 영역. 승인 전에는 희망이 아니라 이미 정해진 값이다. */
    private Set<Long> assignedAreas(Long userId) {
        return userAreaRepository.findByUserId(userId).stream()
                .map(UserArea::getAreaId)
                .collect(Collectors.toSet());
    }

    /** 이 조직의 조직 리더인지. 조직 리더 역할을 가졌는지가 아니다. */
    private boolean isOrgLeaderOf(List<UserRole> actorRoles, Long orgUnitId) {
        return actorRoles.stream()
                .anyMatch(role -> role.getRole() == Role.LEADER
                        && role.getScopeType() == ScopeType.ORG_UNIT
                        && Objects.equals(role.scopeId(), orgUnitId));
    }

    /**
     * 부여하려는 역할이 타당한지 본다.
     *
     * 운영 측 확인(2026-11): 조직단위 1리더는 단위 1의 리더까지만 역할을 줍니다.
     *           조직단위가 다른 경우는 상위 혹은 관리자에서만 처리합니다.
     * 요구사항 표는 리더에게 담당자 역할만 허용하지만 운영 답이 더 넓다.
     * 그 조직의 조직 리더에게만 LEADER 부여를 열어 준다.
     * VIEWER는 validateScopePair에서 전원 차단된다.
     */
    private void validateRoles(boolean admin, List<UserRole> actorRoles,
                               List<RoleAssignmentInput> inputs,
                               Long orgUnitId) {
        boolean orgLeader = isOrgLeaderOf(actorRoles, orgUnitId);

        for (RoleAssignmentInput input : inputs) {
            validateScopePair(input);

            if (admin) {
                continue;
            }

            // 리더가 관리자를 만들지 못하게 막는다
            if (input.role() == Role.ADMIN) {
                throw new ApiException(ErrorCode.FORBIDDEN);
            }

            // 영역 경로로 승인한 사람이 남의 조직 리더를 만드는 것을 막는다
            if (input.role() == Role.LEADER && !orgLeader) {
                throw new ApiException(ErrorCode.FORBIDDEN);
            }

            // 소속은 조직 2로 적어 승인자 검사를 통과한 뒤 역할 범위만 조직 1로
            // 적어 권한을 넓히는 우회를 막는다.
            // scopeType까지 보는 이유는 LEADER/AREA로 영역 리더를 만드는 것을
            // 막기 위해서다
            if (input.scopeType() != ScopeType.ORG_UNIT
                    || !Objects.equals(toId(input.scopeId()), orgUnitId)) {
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
            // VIEWER는 명세에 범위 규칙이 없어 이번 범위에서 제외한다
            case VIEWER -> false;
        };
        if (!valid) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR);
        }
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