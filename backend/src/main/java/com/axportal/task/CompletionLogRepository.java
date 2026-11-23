package com.axportal.task;

import com.axportal.task.domain.CompletionLog;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CompletionLogRepository extends JpaRepository<CompletionLog, Long> {

    /** TSK03 상세의 이력. 오래된 것부터 보여 준다. */
    List<CompletionLog> findByTaskIdOrderByCreatedAtAscIdAsc(Long taskId);

    /** HOM03 피드의 reviewedAt 계산용. 할 일별로 오래된 것부터 읽는다. */
    List<CompletionLog> findByTaskIdInOrderByTaskIdAscCreatedAtAscIdAsc(Collection<Long> taskIds);

    /**
     * HOM03 처리 기록 피드. 볼 수 있는 과정의 기록만, 최신 순으로 읽는다.
     *
     * 범위 조건은 CourseRepository.search와 같은 규칙이다. 두 군데에 적는 꼴이라
     * 한쪽만 고치지 않도록 같이 본다. 보관한 과정의 기록은 뺀다. 영역 리더의 영역은
     * 기록의 할 일 영역으로 본다(질의응답 16번).
     *
     * 기간은 null을 받지 않는다. null 파라미터는 Postgres가 타입을 정하지 못해
     * 거부하므로 호출하는 쪽이 아주 이른 시각과 아주 늦은 시각으로 채운다.
     *
     * reviewState는 COMPLETE 기록에 대해서만 뜻이 있다(호출하는 쪽이 action을 COMPLETE로 맞춘다).
     *   REVIEWED  그 완료 뒤에 확인이 있고, 그 사이에 완료 취소가 없고, 확인 뒤에 확인 취소·완료 취소가 없다
     *   PENDING   확인이 필요한 할 일(needsReview)이고, 확인되지 않았고, 그 뒤에 완료 취소나 다시 완료한 기록이 없다. 지금 확인을 기다리는 완료다
     * 시각이 같은 기록은 구분하지 못한다. 처리는 사람이 누르는 속도라 문제가 되지 않는다.
     */
    @Query("""
            SELECT l FROM CompletionLog l
             WHERE l.action IN :actions
               AND l.createdAt >= :fromAt
               AND l.createdAt < :toAt
               AND (:courseId IS NULL OR l.courseId = :courseId)
               AND EXISTS (
                    SELECT 1 FROM Course c
                     WHERE c.id = l.courseId
                       AND c.businessId = :businessId
                       AND c.archivedAt IS NULL
                       AND (:allOrgUnits = true
                            OR c.orgUnitId IN :orgUnitIds
                            OR EXISTS (SELECT 1 FROM Task ta
                                        WHERE ta.id = l.taskId AND ta.areaId IN :leaderAreaIds)
                            OR (:closedOrgUnits = true AND c.orgUnitId IN (
                                    SELECT o.id FROM OrgUnit o WHERE o.isPublic = true))
                            OR (c.orgUnitId NOT IN (
                                    SELECT o2.id FROM OrgUnit o2 WHERE o2.isPublic = true)
                                AND (:nonClosedAll = true
                                     OR (:assigned = true AND EXISTS (
                                             SELECT 1 FROM CourseAssignee ca
                                              WHERE ca.courseId = c.id AND ca.userId = :userId))))))
               AND (:reviewState IS NULL
                    OR (:reviewState = 'REVIEWED' AND EXISTS (
                            SELECT 1 FROM CompletionLog r
                             WHERE r.taskId = l.taskId
                               AND r.action = :review
                               AND r.createdAt > l.createdAt
                               AND NOT EXISTS (
                                    SELECT 1 FROM CompletionLog y
                                     WHERE y.taskId = l.taskId
                                       AND y.action IN (:cancel, :complete)
                                       AND y.createdAt > l.createdAt
                                       AND y.createdAt < r.createdAt)
                               AND NOT EXISTS (
                                    SELECT 1 FROM CompletionLog x
                                     WHERE x.taskId = l.taskId
                                       AND x.action IN (:cancel, :reviewCancel)
                                       AND x.createdAt > r.createdAt)))
                    OR (:reviewState = 'PENDING'
                        AND EXISTS (
                            SELECT 1 FROM Task t
                             WHERE t.id = l.taskId AND t.needsReview = true)
                        AND NOT EXISTS (
                            SELECT 1 FROM CompletionLog r2
                             WHERE r2.taskId = l.taskId
                               AND r2.action = :review
                               AND r2.createdAt > l.createdAt)
                        AND NOT EXISTS (
                            SELECT 1 FROM CompletionLog z
                             WHERE z.taskId = l.taskId
                               AND z.action IN (:cancel, :complete)
                               AND z.createdAt > l.createdAt)))
             ORDER BY l.createdAt DESC, l.id DESC
            """)
    Page<CompletionLog> searchFeedWith(@Param("businessId") Long businessId,
                                       @Param("userId") Long userId,
                                       @Param("allOrgUnits") boolean allOrgUnits,
                                       @Param("nonClosedAll") boolean nonClosedAll,
                                       @Param("orgUnitIds") Collection<Long> orgUnitIds,
                                       @Param("closedOrgUnits") boolean closedOrgUnits,
                                       @Param("assigned") boolean assigned,
                                       @Param("leaderAreaIds") Collection<Long> leaderAreaIds,
                                       @Param("courseId") Long courseId,
                                       @Param("actions") Collection<CompletionLog.Action> actions,
                                       @Param("reviewState") String reviewState,
                                       @Param("fromAt") OffsetDateTime fromAt,
                                       @Param("toAt") OffsetDateTime toAt,
                                       @Param("review") CompletionLog.Action review,
                                       @Param("cancel") CompletionLog.Action cancel,
                                       @Param("complete") CompletionLog.Action complete,
                                       @Param("reviewCancel") CompletionLog.Action reviewCancel,
                                       Pageable pageable);

    /** 쿼리 안의 열거값은 파라미터로 넘긴다. 중첩 열거형의 리터럴 표기에 기대지 않으려는 것이다. */
    default Page<CompletionLog> searchFeed(Long businessId, Long userId, boolean allOrgUnits,
                                           boolean nonClosedAll, Collection<Long> orgUnitIds,
                                           boolean closedOrgUnits, boolean assigned,
                                           Collection<Long> leaderAreaIds, Long courseId, Collection<CompletionLog.Action> actions,
                                           String reviewState, OffsetDateTime fromAt,
                                           OffsetDateTime toAt, Pageable pageable) {
        return searchFeedWith(businessId, userId, allOrgUnits, nonClosedAll, orgUnitIds,
                closedOrgUnits, assigned, leaderAreaIds, courseId, actions, reviewState, fromAt, toAt,
                CompletionLog.Action.REVIEW, CompletionLog.Action.CANCEL,
                CompletionLog.Action.COMPLETE, CompletionLog.Action.REVIEW_CANCEL, pageable);
    }
}