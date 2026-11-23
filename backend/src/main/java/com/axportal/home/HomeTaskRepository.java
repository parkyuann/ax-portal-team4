package com.axportal.home;

import com.axportal.task.domain.CompletionLog;
import com.axportal.task.domain.Task;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * 홈 화면 집계용 읽기 전용 조회. TaskRepository는 처리 로직과 함께 커서 따로 둔다.
 */
public interface HomeTaskRepository extends Repository<Task, Long> {

    /**
     * 내가 담당자로 걸린 할 일의 마감 정보. 조건은 TSK01 기본 범위(searchMine의
     * ASSIGNED_AREAS)와 같다. 홈의 숫자와 목록의 숫자가 어긋나지 않게 같이 본다.
     * 보관한 과정, 지금 과정 담당자가 아닌 과정, closedVisible이 아니면 폐쇄 조직 과정을 뺀다.
     */
    @Query("""
            SELECT new com.axportal.home.MyTaskRow(t.courseId, t.dueDate, t.completedAt)
              FROM Task t
             WHERE t.businessId = :businessId
               AND EXISTS (SELECT 1 FROM Course c
                            WHERE c.id = t.courseId AND c.archivedAt IS NULL
                              AND (:closedVisible = true OR c.orgUnitId NOT IN (
                                      SELECT o.id FROM OrgUnit o WHERE o.isPublic = true)))
               AND EXISTS (SELECT 1 FROM CourseAssignee ca, Area a
                            WHERE ca.courseId = t.courseId AND ca.userId = :userId
                              AND a.id = ca.areaId
                              AND (ca.areaId = t.areaId OR a.allowCrossAreaRead = true))
               AND EXISTS (SELECT 1 FROM TaskAssignee ta
                            WHERE ta.taskId = t.id AND ta.userId = :userId)
            """)
    List<MyTaskRow> findMine(@Param("businessId") Long businessId,
                             @Param("userId") Long userId,
                             @Param("closedVisible") boolean closedVisible);

    /**
     * HOM02 리더 홈의 대상 할 일. 볼 수 있는 과정의 할 일만 읽는다.
     *
     * 범위 조건은 CourseRepository.search, CompletionLogRepository.searchFeedWith와
     * 같은 규칙이다. 세 군데에 적는 꼴이라 한쪽만 고치지 않도록 같이 본다.
     * 보관한 과정은 뺀다. orgUnitId는 과정의 조직, areaId는 할 일의 영역으로 좁힌다.
     * 영역 리더의 영역(leaderAreaIds)은 과정이 아니라 할 일 단위로 본다(질의응답 16번).
     */
    @Query("""
            SELECT new com.axportal.home.LeaderTaskRow(
                       t.id, t.courseId, t.dueDate, t.completedAt, t.reviewedAt,
                       t.needsReview, t.createdAt)
              FROM Task t
             WHERE t.businessId = :businessId
               AND (:areaId IS NULL OR t.areaId = :areaId)
               AND EXISTS (
                    SELECT 1 FROM Course c
                     WHERE c.id = t.courseId
                       AND c.businessId = :businessId
                       AND c.archivedAt IS NULL
                       AND (:orgUnitId IS NULL OR c.orgUnitId = :orgUnitId)
                       AND (:allOrgUnits = true
                            OR c.orgUnitId IN :orgUnitIds
                            OR t.areaId IN :leaderAreaIds
                            OR (:closedOrgUnits = true AND c.orgUnitId IN (
                                    SELECT o.id FROM OrgUnit o WHERE o.isPublic = true))
                            OR (c.orgUnitId NOT IN (
                                    SELECT o2.id FROM OrgUnit o2 WHERE o2.isPublic = true)
                                AND (:nonClosedAll = true
                                     OR (:assigned = true AND EXISTS (
                                             SELECT 1 FROM CourseAssignee ca
                                              WHERE ca.courseId = c.id AND ca.userId = :userId))))))
            """)
    List<LeaderTaskRow> findForLeader(@Param("businessId") Long businessId,
                                      @Param("userId") Long userId,
                                      @Param("allOrgUnits") boolean allOrgUnits,
                                      @Param("nonClosedAll") boolean nonClosedAll,
                                      @Param("orgUnitIds") Collection<Long> orgUnitIds,
                                      @Param("closedOrgUnits") boolean closedOrgUnits,
                                      @Param("assigned") boolean assigned,
                                      @Param("leaderAreaIds") Collection<Long> leaderAreaIds,
                                      @Param("orgUnitId") Long orgUnitId,
                                      @Param("areaId") Long areaId);

    /**
     * 주별 추이에서 그 시점의 완료 여부를 되짚는 기록. 할 일별로 오래된 것부터 읽는다.
     * 한 번에 넘기는 id 수는 호출하는 쪽이 나눠서 줄인다.
     */
    @Query("""
            SELECT new com.axportal.home.TaskEventRow(l.taskId, l.action, l.createdAt)
              FROM CompletionLog l
             WHERE l.taskId IN :taskIds
               AND l.action IN :actions
             ORDER BY l.taskId ASC, l.createdAt ASC, l.id ASC
            """)
    List<TaskEventRow> findEvents(@Param("taskIds") Collection<Long> taskIds,
                                  @Param("actions") Collection<CompletionLog.Action> actions);
}