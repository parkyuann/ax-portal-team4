package com.axportal.task;

import com.axportal.user.UserRoleRepository;
import com.axportal.user.domain.Role;
import com.axportal.user.domain.UserRole;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 그 사업에서 가진 가장 높은 역할의 등급.
 *
 * 취소 권한이 "처리한 사람보다 한 단계 위"라서 두 사람의 등급을 견줘야 한다
 * (운영 측 답변 2026-10-30 2번). 위계는 명세와 V1 주석대로 ASSIGNEE < LEADER <
 * ADMIN이고, 열람 전용은 위계 밖이라 0이다.
 *
 * 역할은 사업에 묶인다. 사업 A의 리더가 사업 B의 완료를 풀면 안 되므로, 그 사업에
 * 속하지 않는 역할은 세지 않는다. GLOBAL 역할은 businessId가 null이라 모든 사업에서
 * 쓴다.
 *
 * 목록에서도 쓰기 때문에 여러 사람을 한 번에 읽는 길을 둔다. 할 일마다 처리한
 * 사람의 역할을 따로 읽으면 한 쪽에 쿼리가 수십 번 늘어난다.
 */
@Component
@RequiredArgsConstructor
public class RoleRanker {

    /** 역할이 없거나 열람 전용. 아무것도 취소하지 못한다. */
    public static final int NONE = 0;

    /** 담당자. */
    public static final int ASSIGNEE = 1;

    /** 리더. 처리 기록과 리더 홈은 이 등급부터 본다. */
    public static final int LEADER = 2;

    /** 관리자. */
    public static final int ADMIN = 3;

    private final UserRoleRepository userRoleRepository;

    @Transactional(readOnly = true)
    public int rankOf(Long userId, Long businessId) {
        if (userId == null) {
            return NONE;
        }
        return ranksOf(List.of(userId), businessId).getOrDefault(userId, NONE);
    }

    @Transactional(readOnly = true)
    public Map<Long, Integer> ranksOf(Collection<Long> userIds, Long businessId) {
        List<Long> ids = userIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }

        Map<Long, Long> businessByRole = new HashMap<>();
        for (UserRoleRepository.RoleBusiness row
                : userRoleRepository.findRoleBusinessIdsByUserIdIn(ids)) {
            businessByRole.put(row.getRoleId(), row.getBusinessId());
        }

        Map<Long, Integer> ranks = new HashMap<>();
        for (UserRole role : userRoleRepository.findByUserIdIn(ids)) {
            Long roleBusinessId = businessByRole.get(role.getId());
            if (roleBusinessId != null && !roleBusinessId.equals(businessId)) {
                continue;
            }
            ranks.merge(role.getUserId(), rankOf(role.getRole()), Math::max);
        }
        return ranks;
    }

    /**
     * 완료 취소 권한. 관리자는 모든 완료를, 리더는 리더 미만이 처리한 완료를 취소한다.
     * 담당자는 본인이 처리한 완료도 취소하지 못한다. 관리자가 처리한 완료는 관리자만 푼다.
     * TaskCommandService와 TaskQueryService가 같은 판정을 쓴다.
     */
    public static boolean canCancelCompletion(int actorRank, int completerRank) {
        if (actorRank == ADMIN) {
            return true;
        }
        return actorRank == LEADER && completerRank < LEADER;
    }

    private static int rankOf(Role role) {
        return switch (role) {
            case ASSIGNEE -> ASSIGNEE;
            case LEADER -> LEADER;
            case ADMIN -> ADMIN;
            case VIEWER -> NONE;
        };
    }
}