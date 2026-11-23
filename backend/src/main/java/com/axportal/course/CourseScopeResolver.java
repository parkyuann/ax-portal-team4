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
 * 운영 측 질의응답(2026-11-05 공유본)을 따른다. 명세서보다 질의응답이 우선한다.
 *   16번(11/4 최종) 조직 리더는 자기 조직 업무를 영역과 관계없이 보고 확인한다.
 *        영역 리더는 모든 조직의 자기 영역 업무를 보고 확인하고, 소속 조직의 다른
 *        영역은 보기만 한다. 다른 조직의 다른 영역은 보이지 않는다. 두 역할을
 *        가지면 범위를 합친다. 10/30 답변의 "영역이 같아도 다른 조직은 안 보임"은 폐기됐다.
 *   15번  폐쇄 조직은 관리자와 리더에게만 보이고, 다른 조직 리더도 확인까지 한다.
 *
 * 영역 리더는 user_roles에 영역만 있고 조직이 없다(DB CHECK 제약). "소속 조직"은
 * 그 사람의 소속(users.org_unit_id)으로 본다.
 *
 * 영역 리더의 영역은 할 일 단위 조건이라 과정 하나로 접히지 않는다. leaderAreaIds로
 * 넘기고 과정 목록·할 일 조회 쿼리가 할 일의 영역(tasks.area_id)과 견준다.
 *
 * 과정 목록, 할 일 조회·처리, 리더 홈, 처리 기록 피드가 같은 판정을 쓰도록 한 곳에 둔다.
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
        Set<Long> leaderAreaIds = new HashSet<>();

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
                    if (role.getScopeType() == ScopeType.AREA) {
                        // 소속 조직은 조회만 한다. 처리는 자기 영역의 할 일에만 건다
                        Long orgUnitId = orgUnitOf(userId);
                        if (orgUnitId != null) {
                            orgUnitIds.add(orgUnitId);
                        }
                        if (role.getScopeAreaId() != null) {
                            leaderAreaIds.add(role.getScopeAreaId());
                        }
                    } else if (role.getScopeOrgUnitId() != null) {
                        // 리더인 조직은 두 곳에 담는다. 조회 범위와 처리 범위가 갈리기 때문이다
                        orgUnitIds.add(role.getScopeOrgUnitId());
                        leaderOrgUnitIds.add(role.getScopeOrgUnitId());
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
                leaderOrgUnitIds, leaderAreaIds);
    }

    /** 영역 리더의 소속 조직. 소속이 없으면 조회만 하는 조직도 없다. */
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