package com.axportal.task;

import com.axportal.task.domain.Task;
import com.axportal.task.domain.TaskStatus;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TaskRepository extends JpaRepository<Task, Long> {

    /**
     * 미완료일 때만 완료로 바꾸고 바꾼 행 수를 돌려준다.
     *
     * 명세 1.3이 "동시 요청은 DB 조건부 갱신으로 한 건만 상태 전이"를 요구한다.
     * 같은 순간에 둘이 들어오면 늦은 UPDATE가 이긴 쪽 커밋을 기다렸다가 조건을 다시
     * 보고 0건을 돌려준다. 그걸로 진 쪽을 가려 ALREADY_COMPLETED를 내보낸다.
     * 엔티티를 고쳐 저장하는 방식으로 두면 @Version이 먼저 잡아 VERSION_CONFLICT가
     * 나가는데, 명세 TSK04가 정한 코드와 다르다.
     *
     * clearAutomatically로 영속성 컨텍스트를 비운다. 벌크 갱신은 컨텍스트를 건드리지
     * 않아, 그대로 두면 낡은 status와 version이 응답에 실린다. 부르는 쪽은 다시 읽는다.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Task t
               SET t.status = :done, t.completedBy = :actorId, t.completedAt = :now,
                   t.updatedAt = :now, t.version = t.version + 1
             WHERE t.id = :id AND t.status <> :done
            """)
    int completeIfOpen(@Param("id") Long id, @Param("actorId") Long actorId,
                       @Param("now") OffsetDateTime now, @Param("done") TaskStatus done);

    /**
     * 아직 확인되지 않았을 때만 리더 확인을 건다. completeIfOpen과 같은 이유다.
     *
     * 완료됐고 확인이 필요한 할 일만 대상이다. 이미 확인됐으면 0건이고 부르는 쪽이
     * ALREADY_REVIEWED를 내보낸다(명세 TSK06).
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Task t
               SET t.reviewedBy = :actorId, t.reviewedAt = :now,
                   t.updatedAt = :now, t.version = t.version + 1
             WHERE t.id = :id AND t.status = :done AND t.needsReview = true
               AND t.reviewedBy IS NULL
            """)
    int reviewIfNotReviewed(@Param("id") Long id, @Param("actorId") Long actorId,
                            @Param("now") OffsetDateTime now, @Param("done") TaskStatus done);

    /** 과정 기간이 바뀌었을 때 재계산 대상을 모은다. 완료 건은 엔진이 걸러낸다. */
    List<Task> findByCourseId(Long courseId);

    /** 쉬는 날이 바뀐 뒤 다시 잡을 후보(#36). raw_date가 없는 상시 업무는 비교에서 빠진다. */
    List<Task> findByStatusAndRawDateGreaterThanEqual(TaskStatus status, LocalDate from);

    long countByCourseId(Long courseId);

    /**
     * TSK01 내 할 일.
     *
     * scope가 둘이다. 기본(ASSIGNED_AREAS)은 내가 담당자로 걸린 할 일만 본다.
     * ALL_AREAS는 내가 어느 영역으로든 배정된 과정의 할 일을 영역을 가리지 않고
     * 본다. 명세 TSK01이 "담당 영역 외 열람은 별도 scope 요청"이라고 둔 것이다.
     * 넓게 봐도 완료 권한은 늘지 않는다. 그건 처리 API가 따로 검사한다.
     *
     * 보관한 과정의 할 일은 빼고 본다. 목록에서 과정을 숨기면서 그 할 일만 남으면
     * 담당자 화면에 끝난 일이 계속 뜬다.
     *
     * deadlineState는 저장값이 아니라 날짜로 가른다. 임박 경계(dueSoonUntil)는
     * 영업일로 세야 해서 부르는 쪽이 미리 구해 넘긴다.
     *
     * 정렬은 마감이 빠른 순이고 마감 없는 상시 업무를 뒤로 보낸다(명세 F08).
     */
    @Query("""
            SELECT t FROM Task t
             WHERE t.businessId = :businessId
               AND EXISTS (SELECT 1 FROM Course c
                            WHERE c.id = t.courseId AND c.archivedAt IS NULL)
               AND ((:allAreas = false AND EXISTS (
                         SELECT 1 FROM TaskAssignee ta
                          WHERE ta.taskId = t.id AND ta.userId = :userId))
                    OR (:allAreas = true AND EXISTS (
                         SELECT 1 FROM CourseAssignee ca
                          WHERE ca.courseId = t.courseId AND ca.userId = :userId)))
               AND (:courseId IS NULL OR t.courseId = :courseId)
               AND (:status IS NULL OR t.status = :status)
               AND (:q IS NULL OR lower(t.title) LIKE :q)
               AND (:from IS NULL OR (t.dueDate IS NOT NULL AND t.dueDate >= :from))
               AND (:to IS NULL OR (t.dueDate IS NOT NULL AND t.dueDate <= :to))
               AND (:deadlineState IS NULL
                    OR (:deadlineState = 'NO_DUE' AND t.dueDate IS NULL)
                    OR (:deadlineState = 'OVERDUE'
                        AND t.completedAt IS NULL AND t.dueDate < :today)
                    OR (:deadlineState = 'DUE_SOON'
                        AND t.completedAt IS NULL
                        AND t.dueDate >= :today AND t.dueDate <= :dueSoonUntil)
                    OR (:deadlineState = 'WITHIN_7_DAYS'
                        AND t.completedAt IS NULL
                        AND t.dueDate > :dueSoonUntil AND t.dueDate <= :within7Days)
                    OR (:deadlineState = 'NORMAL'
                        AND t.dueDate IS NOT NULL
                        AND (t.completedAt IS NOT NULL OR t.dueDate > :within7Days)))
             ORDER BY t.dueDate ASC NULLS LAST, t.id ASC
            """)
    Page<Task> searchMine(@Param("businessId") Long businessId,
                          @Param("userId") Long userId,
                          @Param("allAreas") boolean allAreas,
                          @Param("courseId") Long courseId,
                          @Param("status") TaskStatus status,
                          @Param("q") String q,
                          @Param("from") LocalDate from,
                          @Param("to") LocalDate to,
                          @Param("deadlineState") String deadlineState,
                          @Param("today") LocalDate today,
                          @Param("dueSoonUntil") LocalDate dueSoonUntil,
                          @Param("within7Days") LocalDate within7Days,
                          Pageable pageable);

    /**
     * TSK02 과정별 할 일. 과정을 볼 수 있는지는 부르는 쪽이 먼저 검사한다.
     *
     * 영역으로 거르지 않으면 그 과정의 모든 영역이 나온다. 리더는 자기 조직 과정이면
     * 영역을 가리지 않고 본다(운영 측 답변 2026-10-30 1번).
     *
     * 마감 없는 상시 업무도 포함한다(명세 TSK02). 정렬에서 뒤로 보낼 뿐이다.
     */
    @Query("""
            SELECT t FROM Task t
             WHERE t.courseId = :courseId
               AND (:areaId IS NULL OR t.areaId = :areaId)
               AND (:status IS NULL OR t.status = :status)
               AND (:q IS NULL OR lower(t.title) LIKE :q)
             ORDER BY t.dueDate ASC NULLS LAST, t.cycleNo ASC, t.id ASC
            """)
    Page<Task> searchByCourse(@Param("courseId") Long courseId,
                              @Param("areaId") Long areaId,
                              @Param("status") TaskStatus status,
                              @Param("q") String q,
                              Pageable pageable);
}