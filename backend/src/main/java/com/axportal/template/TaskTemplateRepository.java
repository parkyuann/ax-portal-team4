package com.axportal.template;

import com.axportal.template.domain.TaskTemplate;
import java.util.List;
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
    /**
     * 목록 조회. q는 서비스가 만든 소문자 LIKE 패턴을 그대로 받는다.
     *
     * 쿼리에서 concat으로 %를 붙이지 않는 이유는 값이 null일 때 그 파라미터의 타입이
     * 정해지지 않아서다. Postgres가 bytea로 읽고 lower()에 넣을 수 없다고 거부해
     * q 없이 목록을 부르면 500이 난다. 패턴을 미리 만들어 LIKE의 오른쪽에 바로 두면
     * lower()가 컬럼에만 걸려 그 문제가 생길 자리가 없다. 과정·문서 목록도 같다.
     */
    @Query("""
            SELECT t FROM TaskTemplate t
             WHERE t.businessId = :businessId
               AND (:active IS NULL OR t.active = :active)
               AND (:q IS NULL
                    OR lower(t.name) LIKE :q
                    OR lower(t.templateKey) LIKE :q)
             ORDER BY t.stage ASC, t.id ASC
            """)
    Page<TaskTemplate> search(@Param("businessId") Long businessId,
                              @Param("q") String q,
                              @Param("active") Boolean active,
                              Pageable pageable);

    /** 등록 전 키 중복 확인. 유일 제약과 같은 범위다. */
    boolean existsByBusinessIdAndTemplateKey(Long businessId, String templateKey);

    /**
     * 과정 등록이 할 일을 찍을 때 쓴다. 내려둔 템플릿은 빼고 가져온다.
     * 정렬을 목록과 같게 둬서 할 일이 만들어지는 순서가 화면 순서와 맞는다.
     */
    List<TaskTemplate> findByBusinessIdAndActiveTrueOrderByStageAscIdAsc(Long businessId);

    /** 내보내기용. 비활성 템플릿도 포함한다. */
    List<TaskTemplate> findByBusinessIdOrderByStageAscIdAsc(Long businessId);
}
