package com.axportal.lookup;

import com.axportal.lookup.domain.Business;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BusinessRepository extends JpaRepository<Business, Long> {

    List<Business> findByActiveTrueOrderByDisplayOrderAsc();

    /**
     * 이 사람이 접근할 수 있는 사업.
     * 전역(GLOBAL) 범위 역할이 하나라도 있으면 활성 사업 전부, 그 외에는 소속 조직·담당 영역·역할 범위가 걸린 사업만.
     */
    @Query(value = """
            SELECT DISTINCT b.* FROM businesses b
            WHERE b.active = true
              AND (
                EXISTS (SELECT 1 FROM user_roles r
                         WHERE r.user_id = :userId
                           AND r.scope_type = 'GLOBAL')
                OR b.id IN (SELECT o.business_id FROM org_units o
                             JOIN users u ON u.org_unit_id = o.id
                            WHERE u.id = :userId)
                OR b.id IN (SELECT a.business_id FROM areas a
                             JOIN user_areas ua ON ua.area_id = a.id
                            WHERE ua.user_id = :userId)
                OR b.id IN (SELECT o.business_id FROM org_units o
                             JOIN user_roles r ON r.scope_org_unit_id = o.id
                            WHERE r.user_id = :userId)
                OR b.id IN (SELECT a.business_id FROM areas a
                             JOIN user_roles r ON r.scope_area_id = a.id
                            WHERE r.user_id = :userId)
              )
            ORDER BY b.display_order, b.id
            """, nativeQuery = true)
    List<Business> findAccessibleByUserId(@Param("userId") Long userId);
}