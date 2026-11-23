package com.axportal.user;

import com.axportal.user.domain.UserRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface UserRoleRepository extends JpaRepository<UserRole, Long> {

    List<UserRole> findByUserId(Long userId);

    /** 목록 조립용. 사용자마다 조회하지 않도록 한 번에 읽는다. */
    List<UserRole> findByUserIdIn(Collection<Long> userIds);

    void deleteByUserId(Long userId);

    /**
     * 역할이 각각 어느 사업에 속하는지.
     *
     * GLOBAL 역할(관리자)은 businessId가 null이다. 특정 사업에 묶이지 않고
     * 모든 사업에서 쓸 수 있다는 뜻이다.
     *
     * 활성 컨텍스트의 사업·역할 짝을 맞추는 데 쓴다(AUTH07). 사업 A를 보면서
     * 사업 B의 리더 권한으로 판정하면 조회 필터와 권한 판정이 어긋난다.
     *
     * 별칭에 따옴표를 둔 이유는 Postgres가 따옴표 없는 별칭을 소문자로 바꾸기 때문이다.
     */
    @Query(value = """
            SELECT r.id AS "roleId",
                   COALESCE(o.business_id, a.business_id) AS "businessId"
              FROM user_roles r
              LEFT JOIN org_units o ON o.id = r.scope_org_unit_id
              LEFT JOIN areas a ON a.id = r.scope_area_id
             WHERE r.user_id IN (:userIds)
            """, nativeQuery = true)
    List<RoleBusiness> findRoleBusinessIdsByUserIdIn(@Param("userIds") Collection<Long> userIds);

    /** 한 사람분. 목록 경로와 같은 쿼리를 써서 판정 기준이 갈리지 않게 한다. */
    default List<RoleBusiness> findRoleBusinessIds(Long userId) {
        return findRoleBusinessIdsByUserIdIn(List.of(userId));
    }

    /** 역할 한 건과 그 역할이 속한 사업. */
    interface RoleBusiness {
        Long getRoleId();

        Long getBusinessId();
    }
}