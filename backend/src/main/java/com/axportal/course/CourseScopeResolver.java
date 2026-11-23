package com.axportal.course;

import com.axportal.user.UserRepository;
import com.axportal.user.UserRoleRepository;
import com.axportal.user.domain.Role;
import com.axportal.user.domain.ScopeType;
import com.axportal.user.domain.User;
import com.axportal.user.domain.UserRole;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 역할을 보고 그 사업에서 볼 수 있는 과정의 범위를 정한다.
 *
 * 운영 측 답변(2026-10-30)을 따른다.
 *   1번  리더는 자기 조직 과정의 업무를 영역과 관계없이 모두 본다. 다른 조직
 *        과정은 보이지 않고, 예외는 폐쇄된 조직의 과정뿐이다. 노션 명세서의
 *        "영역 범위 리더는 모든 조직 단위의 과정을 본다"보다 이 답이 우선한다.
 *   3번  폐쇄된 조직은 관리자와 리더에게만 보인다. 담당자와 열람 전용에게는
 *        보이지 않는다.
 *
 * 영역 범위 리더는 user_roles에 영역만 있고 조직이 없다(DB CHECK 제약). 그래서
 * "자기 조직"을 그 사람의 소속(users.org_unit_id)으로 본다. 답변에 적힌 말이
 * 아니라 달리 가져올 데가 없어 정한 것이다.
 *
 * 조회 범위와 처리 범위를 따로 담는다. 조직 범위 열람 전용의 조직도 조회 범위에는
 * 들어가야 하는데, 그 하나만 보고 처리까지 허용하면 열람 전용이 리더 확인을 하게 된다.
 *
 * 과정 목록과 할 일 조회가 같은 판정을 쓰도록 한 곳에 둔다.
 */
@Component
@RequiredArgsConstructor
public class CourseScopeResolver {

    private final UserRoleRepository userRoleRepository;
    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public CourseScope resolve(Long userId, Long businessId) {
        Map<Long, Long> businessByRole = businessByRole(userId);

        boolean allOrgUnits = false;
        boolean nonClosedAll = false;
        boolean closedOrgUnits = false;
        boolean assigned = false;
        Set<Long> orgUnitIds = new HashSet<>();
        Set<Long> leaderOrgUnitIds = new HashSet<>();

        for (UserRole role : userRoleRepository.findByUserId(userId)) {
            // GLOBAL 역할은 businessId가 null이라 모든 사업에서 쓴다.
            // 다른 사업에 묶인 역할로 이 사업을 보면 조회 범위와 권한 판정이 어긋난다
            Long roleBusinessId = businessByRole.get(role.getId());
            if (roleBusinessId != null && !roleBusinessId.equals(businessId)) {
                continue;
            }

            switch (role.getRole()) {
                case ADMIN -> allOrgUnits = true;
                case LEADER -> {
                    closedOrgUnits = true;
                    Long orgUnitId = role.getScopeType() == ScopeType.AREA
                            ? orgUnitOf(userId)
                            : role.getScopeOrgUnitId();
                    if (orgUnitId != null) {
                        // 리더인 조직은 두 곳에 담는다. 조회 범위와 처리 범위가 갈리기 때문이다
                        orgUnitIds.add(orgUnitId);
                        leaderOrgUnitIds.add(orgUnitId);
                    }
                }
                case ASSIGNEE -> assigned = true;
                case VIEWER -> {
                    if (role.getScopeType() == ScopeType.GLOBAL) {
                        nonClosedAll = true;
                    } else if (role.getScopeOrgUnitId() != null) {
                        orgUnitIds.add(role.getScopeOrgUnitId());
                    }
                }
            }
        }

        return new CourseScope(allOrgUnits, nonClosedAll, orgUnitIds, closedOrgUnits, assigned,
                leaderOrgUnitIds);
    }

    /** 영역 범위 리더의 자기 조직. 소속이 없으면 보이는 조직도 없다. */
    private Long orgUnitOf(Long userId) {
        return userRepository.findById(userId).map(User::getOrgUnitId).orElse(null);
    }

    private Map<Long, Long> businessByRole(Long userId) {
        Map<Long, Long> byRole = new HashMap<>();
        for (UserRoleRepository.RoleBusiness row : userRoleRepository.findRoleBusinessIds(userId)) {
            byRole.put(row.getRoleId(), row.getBusinessId());
        }
        return byRole;
    }
}