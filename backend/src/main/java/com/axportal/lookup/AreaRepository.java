package com.axportal.lookup;

import com.axportal.lookup.domain.Area;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AreaRepository extends JpaRepository<Area, Long> {

    /** LST02. active를 생략한 경우. 비활성까지 전부 보여준다. */
    List<Area> findByBusinessIdOrderByDisplayOrderAscIdAsc(Long businessId);

    List<Area> findByBusinessIdAndActiveOrderByDisplayOrderAscIdAsc(Long businessId, boolean active);
}