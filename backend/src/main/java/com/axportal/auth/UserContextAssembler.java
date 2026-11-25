package com.axportal.auth;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.lookup.BusinessRepository;
import com.axportal.lookup.domain.Business;
import com.axportal.lookup.dto.BusinessResponse;
import com.axportal.user.UserAreaRepository;
import com.axportal.user.UserRepository;
import com.axportal.user.UserRoleRepository;
import com.axportal.user.domain.User;
import com.axportal.user.domain.UserArea;
import com.axportal.user.domain.UserRole;
import com.axportal.user.dto.RoleAssignmentResponse;
import com.axportal.user.dto.UserContextResponse;
import com.axportal.user.dto.UserResponse;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * UserContext를 한 곳에서 만든다.
 * 로그인 응답(AUTH11)과 내 정보(AUTH06), 컨텍스트 전환(AUTH07)이 같은 모양이어야
 * 하므로 조립을 공유한다.
 *
 * 활성 사업·역할은 인자로 받는다. 세션은 컨트롤러가 읽고 쓴다. 여기서 세션을 알면
 * 목록 조립처럼 세션과 무관한 경로까지 웹에 묶인다.
 */
@Component
@RequiredArgsConstructor
public class UserContextAssembler {

    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final UserAreaRepository userAreaRepository;
    private final BusinessRepository businessRepository;

    @Transactional(readOnly = true)
    public UserContextResponse assemble(Long userId) {
        return assemble(userId, null);
    }

    @Transactional(readOnly = true)
    public UserContextResponse assemble(User user) {
        return assemble(user, null);
    }

    @Transactional(readOnly = true)
    public UserContextResponse assemble(Long userId, ActiveContext chosen) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        return assemble(user, chosen);
    }

    /**
     * chosen이 null이면 아직 고른 적이 없다는 뜻이고 기본값을 계산한다.
     * 로그인 직후가 그렇다.
     */
    @Transactional(readOnly = true)
    public UserContextResponse assemble(User user, ActiveContext chosen) {
        List<UserRole> roles = userRoleRepository.findByUserId(user.getId());
        UserResponse userResponse = toUserResponse(user, roles);

        // 승인 전에는 접근 가능한 사업이 없다
        List<BusinessResponse> businesses = user.isActive()
                ? businessRepository.findAccessibleByUserId(user.getId()).stream()
                  .map(this::toBusinessResponse)
                  .toList()
                : List.of();

        ActiveIds active = resolveActive(businesses, userResponse.roles(), chosen);

        return new UserContextResponse(
                userResponse,
                businesses,
                active.businessId(),
                active.roleAssignmentId(),
                Permissions.of(roles),
                user.isReadOnly());
    }

    /** 사용자 한 건을 명세 15절 User 모양으로 만든다. 승인 응답에서도 쓴다. */
    @Transactional(readOnly = true)
    public UserResponse toUserResponse(User user) {
        return toUserResponse(user, userRoleRepository.findByUserId(user.getId()));
    }

    /**
     * 목록용 조립(USR01·USR02).
     * 단건 경로를 반복하면 사용자마다 역할·영역 조회가 나가므로, 역할과 영역을
     * 한 번씩만 읽어 사용자별로 나눈다.
     */
    @Transactional(readOnly = true)
    public List<UserResponse> toUserResponses(List<User> users) {
        if (users.isEmpty()) {
            return List.of();
        }

        List<Long> userIds = users.stream().map(User::getId).toList();

        Map<Long, List<UserRole>> rolesByUser = userRoleRepository.findByUserIdIn(userIds)
                .stream()
                .collect(Collectors.groupingBy(UserRole::getUserId));

        Map<Long, List<String>> areasByUser = userAreaRepository.findByUserIdIn(userIds)
                .stream()
                .collect(Collectors.groupingBy(UserArea::getUserId,
                        Collectors.mapping(
                                userArea -> String.valueOf(userArea.getAreaId()),
                                Collectors.toList())));

        Map<Long, String> businessByRole = businessByRole(userIds);

        return users.stream()
                .map(user -> build(user,
                        rolesByUser.getOrDefault(user.getId(), List.of()),
                        areasByUser.getOrDefault(user.getId(), List.of()),
                        businessByRole))
                .toList();
    }

    private UserResponse toUserResponse(User user, List<UserRole> roles) {
        List<String> areaIds = userAreaRepository.findByUserId(user.getId()).stream()
                .map(userArea -> String.valueOf(userArea.getAreaId()))
                .toList();
        return build(user, roles, areaIds, businessByRole(List.of(user.getId())));
    }

    private UserResponse build(User user, List<UserRole> roles, List<String> areaIds,
                               Map<Long, String> businessByRole) {
        List<RoleAssignmentResponse> roleResponses = roles.stream()
                .map(role -> new RoleAssignmentResponse(
                        String.valueOf(role.getId()),
                        role.getRole(),
                        role.getScopeType(),
                        toId(role.scopeId()),
                        businessByRole.get(role.getId())))
                .toList();

        return new UserResponse(
                String.valueOf(user.getId()),
                user.getName(),
                user.getEmail(),
                user.getStatus(),
                toId(user.getOrgUnitId()),
                areaIds,
                roleResponses,
                user.getVersion());
    }

    /**
     * 역할 → 사업. GLOBAL 역할은 값이 없어 get이 null을 준다.
     * Collectors.toMap은 null 값을 받지 못해 직접 담는다.
     */
    private Map<Long, String> businessByRole(Collection<Long> userIds) {
        Map<Long, String> byRole = new HashMap<>();
        for (UserRoleRepository.RoleBusiness row
                : userRoleRepository.findRoleBusinessIdsByUserIdIn(userIds)) {
            byRole.put(row.getRoleId(), toId(row.getBusinessId()));
        }
        return byRole;
    }

    /**
     * 활성 사업·역할을 정한다.
     *
     * 고른 값이 더 이상 유효하지 않으면 조용히 기본값으로 되돌린다. 권한이 줄어드는
     * 것은 정상적인 운영이고, 남은 권한으로 계속 쓸 수 있으면 막을 이유가 없다.
     * 그래서 /me는 이 경우에도 200이다.
     */
    private ActiveIds resolveActive(List<BusinessResponse> businesses,
                                    List<RoleAssignmentResponse> roles,
                                    ActiveContext chosen) {
        if (businesses.isEmpty()) {
            return new ActiveIds(null, null);
        }

        String businessId = resolveBusiness(businesses, chosen);

        // 고른 적이 없거나, 고른 사업에 더 이상 접근할 수 없어 다른 사업으로 넘어간 경우
        if (chosen == null || !businessId.equals(toId(chosen.businessId()))) {
            return new ActiveIds(businessId, firstFitting(roles, businessId));
        }

        // 역할 없이 보기를 고른 경우다. 기본 역할로 되돌리지 않는다
        if (chosen.roleAssignmentId() == null) {
            return new ActiveIds(businessId, null);
        }

        String roleId = toId(chosen.roleAssignmentId());
        boolean stillUsable = roles.stream()
                .anyMatch(role -> role.id().equals(roleId) && fitsBusiness(role, businessId));
        return new ActiveIds(businessId, stillUsable ? roleId : firstFitting(roles, businessId));
    }

    private String resolveBusiness(List<BusinessResponse> businesses, ActiveContext chosen) {
        String wanted = chosen == null ? null : toId(chosen.businessId());
        return businesses.stream()
                .map(BusinessResponse::id)
                .filter(id -> id.equals(wanted))
                .findFirst()
                .orElse(businesses.get(0).id());
    }

    /** 그 사업에서 쓸 수 있는 첫 역할. 없으면 null이고 역할 없이 보게 된다. */
    private String firstFitting(List<RoleAssignmentResponse> roles, String businessId) {
        return roles.stream()
                .filter(role -> fitsBusiness(role, businessId))
                .map(RoleAssignmentResponse::id)
                .findFirst()
                .orElse(null);
    }

    /** GLOBAL 역할은 사업에 묶이지 않아 어느 사업에서나 쓸 수 있다. */
    private boolean fitsBusiness(RoleAssignmentResponse role, String businessId) {
        return role.businessId() == null || role.businessId().equals(businessId);
    }

    private BusinessResponse toBusinessResponse(Business business) {
        return new BusinessResponse(
                String.valueOf(business.getId()),
                business.getCode(),
                business.getName(),
                business.isActive(),
                business.getDisplayOrder(),
                business.getVersion());
    }

    private String toId(Long value) {
        return value == null ? null : String.valueOf(value);
    }

    private record ActiveIds(String businessId, String roleAssignmentId) {
    }
}