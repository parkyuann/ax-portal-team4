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
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * UserContext 를 한 곳에서 만든다.
 * 로그인 응답(AUTH11)과 내 정보(AUTH06)가 같은 모양이어야 하므로 조립을 공유한다.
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
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        return assemble(user);
    }

    @Transactional(readOnly = true)
    public UserContextResponse assemble(User user) {
        List<UserRole> roles = userRoleRepository.findByUserId(user.getId());
        UserResponse userResponse = toUserResponse(user, roles);

        // 승인 전에는 접근 가능한 사업이 없다
        List<BusinessResponse> businesses = user.isActive()
                ? businessRepository.findAccessibleByUserId(user.getId()).stream()
                  .map(this::toBusinessResponse)
                  .toList()
                : List.of();

        return new UserContextResponse(
                userResponse,
                businesses,
                businesses.isEmpty() ? null : businesses.get(0).id(),
                userResponse.roles().isEmpty() ? null : userResponse.roles().get(0).id(),
                Permissions.of(roles));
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

        return users.stream()
                .map(user -> build(user,
                        rolesByUser.getOrDefault(user.getId(), List.of()),
                        areasByUser.getOrDefault(user.getId(), List.of())))
                .toList();
    }

    private UserResponse toUserResponse(User user, List<UserRole> roles) {
        List<String> areaIds = userAreaRepository.findByUserId(user.getId()).stream()
                .map(userArea -> String.valueOf(userArea.getAreaId()))
                .toList();
        return build(user, roles, areaIds);
    }

    private UserResponse build(User user, List<UserRole> roles, List<String> areaIds) {
        List<RoleAssignmentResponse> roleResponses = roles.stream()
                .map(role -> new RoleAssignmentResponse(
                        String.valueOf(role.getId()),
                        role.getRole(),
                        role.getScopeType(),
                        toId(role.scopeId())))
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
}