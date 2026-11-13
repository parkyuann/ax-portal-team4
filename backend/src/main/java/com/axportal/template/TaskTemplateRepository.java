package com.axportal.template;

import com.axportal.template.domain.TaskTemplate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TaskTemplateRepository extends JpaRepository<TaskTemplate, Long> {

    /**
     * TPL01 목록. businessId는 필수고 q·active는 선택이다.
     *
     * q는 이름과 키를 함께 본다. 관리자가 화면에서 찾을 때 둘 중 뭘 기억하는지
     * 알 수 없어서다.
     *
     * 정렬은 stage·id다. 단계 순으로 보는 화면이라 그렇게 두고, 같은 단계 안에서는
     * 등록 순으로 고정해 페이지를 넘길 때 순서가 흔들리지 않게 한다.
     */
    @Query("""
            SELECT t FROM TaskTemplate t
             WHERE t.businessId = :businessId
               AND (:active IS NULL OR t.active = :active)
               AND (:q IS NULL
                    OR lower(t.name) LIKE lower(concat('%', :q, '%'))
                    OR lower(t.templateKey) LIKE lower(concat('%', :q, '%')))
             ORDER BY t.stage ASC, t.id ASC
            """)
    Page<TaskTemplate> search(@Param("businessId") Long businessId,
                              @Param("q") String q,
                              @Param("active") Boolean active,
                              Pageable pageable);
}