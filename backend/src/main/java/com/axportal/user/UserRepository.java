package com.axportal.user;

import com.axportal.user.domain.AuthProviderType;
import com.axportal.user.domain.User;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {

    /** 사람 식별은 (provider, providerId). 이메일 변경에 영향받지 않음. */
    Optional<User> findByProviderAndProviderId(AuthProviderType provider, String providerId);

    Optional<User> findByEmail(String email);

    /** 가져오기가 CSV의 이메일로 담당자를 찾는다. 대소문자를 구분하지 않는다. */
    @Query("SELECT u FROM User u WHERE lower(u.email) IN :emails")
    List<User> findByLowerEmailIn(@Param("emails") Collection<String> emails);

    /**
     * USR01 사용자 목록.
     *
     * 권한 범위는 서비스에서 계산해 넘긴다. 쿼리에 역할 판정을 넣으면 승인 쪽 규칙과
     * 두 곳에서 관리하게 되어 어긋나기 쉽다.
     *   admin           전체를 본다
     *   myOrgUnits      내가 리더인 조직
     *   actorOrgUnitId  내 소속 조직. 영역 경로에서만 쓴다
     *   myAreas         내가 리더인 영역
     *
     * 영역 경로는 배정 영역이 모두 내 담당이어야 통과한다. 내 영역 밖의 배정이
     * 하나라도 있으면 제외하고, 배정이 아예 없는 사람도 제외한다. 승인 규칙과 같다.
     *
     * 빈 목록을 IN 에 넣으면 문법 오류라 서비스가 -1 을 채워 보낸다.
     * 바인딩 파라미터만으로는 타입을 못 정하는 자리가 있어 CAST 로 알려 준다.
     *
     * 정렬은 가장 최근 신청 시각 오름차순이다. 승인 화면에서 오래 기다린 사람이
     * 위로 와야 하는데, users.created_at 은 재신청해도 바뀌지 않아 오늘 신청한
     * 재신청자가 줄 앞에 서게 된다. 신청 기록이 없는 사용자는 계정 생성 시각을 쓴다.
     *
     * countQuery 는 같은 WHERE 절을 복사한 것이다. 조건을 고치면 둘 다 고쳐야
     * 목록과 건수가 어긋나지 않는다.
     */
    @Query(value = """
            SELECT u.* FROM users u
             WHERE (
                       :admin = true
                    OR u.org_unit_id IN (:myOrgUnits)
                    OR (
                           CAST(:actorOrgUnitId AS bigint) IS NOT NULL
                       AND u.org_unit_id = :actorOrgUnitId
                       AND EXISTS (SELECT 1 FROM user_areas ua WHERE ua.user_id = u.id)
                       AND NOT EXISTS (
                               SELECT 1 FROM user_areas ua
                                WHERE ua.user_id = u.id
                                  AND ua.area_id NOT IN (:myAreas))
                       )
                   )
               AND (CAST(:status AS varchar) IS NULL OR u.status = :status)
               AND (CAST(:orgUnitId AS bigint) IS NULL OR u.org_unit_id = :orgUnitId)
               AND (CAST(:areaId AS bigint) IS NULL
                    OR EXISTS (SELECT 1 FROM user_areas ua
                                WHERE ua.user_id = u.id AND ua.area_id = :areaId))
               AND (CAST(:q AS varchar) IS NULL
                    OR u.name ILIKE CONCAT('%', CAST(:q AS varchar), '%')
                    OR u.email ILIKE CONCAT('%', CAST(:q AS varchar), '%'))
             ORDER BY COALESCE(
                          (SELECT max(a.applied_at) FROM signup_applications a
                            WHERE a.user_id = u.id),
                          u.created_at),
                      u.id
            """,
            countQuery = """
            SELECT count(*) FROM users u
             WHERE (
                       :admin = true
                    OR u.org_unit_id IN (:myOrgUnits)
                    OR (
                           CAST(:actorOrgUnitId AS bigint) IS NOT NULL
                       AND u.org_unit_id = :actorOrgUnitId
                       AND EXISTS (SELECT 1 FROM user_areas ua WHERE ua.user_id = u.id)
                       AND NOT EXISTS (
                               SELECT 1 FROM user_areas ua
                                WHERE ua.user_id = u.id
                                  AND ua.area_id NOT IN (:myAreas))
                       )
                   )
               AND (CAST(:status AS varchar) IS NULL OR u.status = :status)
               AND (CAST(:orgUnitId AS bigint) IS NULL OR u.org_unit_id = :orgUnitId)
               AND (CAST(:areaId AS bigint) IS NULL
                    OR EXISTS (SELECT 1 FROM user_areas ua
                                WHERE ua.user_id = u.id AND ua.area_id = :areaId))
               AND (CAST(:q AS varchar) IS NULL
                    OR u.name ILIKE CONCAT('%', CAST(:q AS varchar), '%')
                    OR u.email ILIKE CONCAT('%', CAST(:q AS varchar), '%'))
            """,
            nativeQuery = true)
    Page<User> search(@Param("admin") boolean admin,
                      @Param("myOrgUnits") Collection<Long> myOrgUnits,
                      @Param("actorOrgUnitId") Long actorOrgUnitId,
                      @Param("myAreas") Collection<Long> myAreas,
                      @Param("status") String status,
                      @Param("orgUnitId") Long orgUnitId,
                      @Param("areaId") Long areaId,
                      @Param("q") String q,
                      Pageable pageable);
}