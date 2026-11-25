package com.axportal.course;

import com.axportal.course.domain.Course;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CourseRepository extends JpaRepository<Course, Long> {

    /** 등록 전 외부 키 중복 확인. 유일 제약과 같은 범위(시스템 전체)다. */
    boolean existsByExternalKey(String externalKey);

    /** 가져오기가 같은 키를 다시 받았을 때 고칠 행을 찾는다. */
    Optional<Course> findByBusinessIdAndExternalKey(Long businessId, String externalKey);

    /** 가져오기가 파일의 외부 키를 쓰는 과정을 사업과 관계없이 한 번에 찾는다. */
    List<Course> findByExternalKeyIn(Collection<String> externalKeys);

    /** 가져오기가 사업의 기존 과정을 한 번에 읽는다. 보관한 과정도 포함한다. */
    List<Course> findByBusinessId(Long businessId);

    /**
     * CRS01 목록. 볼 수 있는 범위 안에서만 찾는다.
     *
     * 범위는 CourseScope가 접어 둔 값으로 들어온다. 하나라도 걸리면 보인다.
     *   allOrgUnits     폐쇄를 포함해 전부(관리자)
     *   orgUnitIds      그 조직 단위의 과정
     *   closedOrgUnits  폐쇄 조직의 과정 전부(리더)
     *   nonClosedAll    폐쇄를 뺀 전부(전체 범위 열람 전용)
     *   assigned        본인이 배정된 과정(담당자)
     *   leaderAreaIds   그 영역의 할 일이 하나라도 있는 과정(영역 리더, 조직 무관)
     *
     * 폐쇄 조직(org_units.is_public)은 운영이 끝나 기록 열람용으로 남긴 조직이다.
     * 관리자와 리더에게만 보이고 담당자와 열람 전용에게는 보이지 않는다
     * (운영 측 답변 2026-10-30 3번). 그래서 nonClosedAll과 assigned는 폐쇄를
     * 빼는 조건을 함께 건다.
     *
     * 보관한 과정은 빼고 본다. 처리 기록 때문에 지우지 않고 남겨 둔 행이라
     * 목록에 끼면 운영이 끝난 과정이 계속 보인다.
     *
     * status는 저장 컬럼이 아니라 오늘 날짜로 가른다. 날짜가 지나면 저장값이
     * 틀려지므로 둘 수 없다.
     *
     * q는 과정명과 외부 키를 함께 본다. 외부 시스템에서 키를 보고 찾아오는
     * 경우가 있어서다. 찾을 말은 소문자 LIKE 패턴으로 만들어 넘어온다.
     * concat 안에 넣으면 값이 null일 때 파라미터 타입이 정해지지 않아
     * Postgres가 lower(bytea)로 읽고 거부한다.
     */
    @Query("""
            SELECT c FROM Course c
             WHERE c.businessId = :businessId
               AND c.archivedAt IS NULL
               AND (:allOrgUnits = true
                    OR c.orgUnitId IN :orgUnitIds
                    OR (:closedOrgUnits = true AND c.orgUnitId IN (
                            SELECT o.id FROM OrgUnit o WHERE o.isPublic = true))
                    OR EXISTS (SELECT 1 FROM Task tk
                                WHERE tk.courseId = c.id AND tk.areaId IN :leaderAreaIds)
                    OR (c.orgUnitId NOT IN (
                            SELECT o2.id FROM OrgUnit o2 WHERE o2.isPublic = true)
                        AND (:nonClosedAll = true
                             OR (:assigned = true AND EXISTS (
                                     SELECT 1 FROM CourseAssignee ca
                                      WHERE ca.courseId = c.id AND ca.userId = :userId)))))
               AND (:q IS NULL
                    OR lower(c.name) LIKE :q
                    OR lower(c.externalKey) LIKE :q)
               AND (:orgUnitId IS NULL OR c.orgUnitId = :orgUnitId)
               AND (:areaId IS NULL OR EXISTS (
                        SELECT 1 FROM CourseAssignee ca2
                         WHERE ca2.courseId = c.id AND ca2.areaId = :areaId))
               AND (:status IS NULL
                    OR (:status = 'UPCOMING' AND c.startDate > :today)
                    OR (:status = 'ONGOING' AND c.startDate <= :today AND c.endDate >= :today)
                    OR (:status = 'ENDED' AND c.endDate < :today))
             ORDER BY c.startDate DESC, c.id DESC
            """)
    Page<Course> search(@Param("businessId") Long businessId,
                        @Param("userId") Long userId,
                        @Param("allOrgUnits") boolean allOrgUnits,
                        @Param("nonClosedAll") boolean nonClosedAll,
                        @Param("orgUnitIds") Collection<Long> orgUnitIds,
                        @Param("closedOrgUnits") boolean closedOrgUnits,
                        @Param("assigned") boolean assigned,
                        @Param("leaderAreaIds") Collection<Long> leaderAreaIds,
                        @Param("q") String q,
                        @Param("orgUnitId") Long orgUnitId,
                        @Param("areaId") Long areaId,
                        @Param("status") String status,
                        @Param("today") LocalDate today,
                        Pageable pageable);
}