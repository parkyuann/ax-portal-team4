package com.axportal.lookup;

import com.axportal.lookup.domain.OrgUnit;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrgUnitRepository extends JpaRepository<OrgUnit, Long> {

    /** AUTH09. 재신청 때 고를 수 있는 조직. 운영이 끝난 조직은 제외한다. */
    List<OrgUnit> findByActiveTrueAndIsPublicFalseOrderByDisplayOrderAscIdAsc();
}