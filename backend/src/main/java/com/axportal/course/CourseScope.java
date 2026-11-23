package com.axportal.course;

import java.util.Set;

/**
 * 한 사람이 그 사업에서 볼 수 있는 과정의 범위.
 *
 * 역할을 훑어 접은 값이다. 한 사람이 역할을 여럿 가질 수 있어 합집합이고,
 * 하나라도 걸리면 보인다.
 *
 * 폐쇄 조직(org_units.is_public)이 규칙을 가른다. 운영이 끝나 기록 열람용으로
 * 남긴 조직이라, 관리자와 리더에게는 조직을 가리지 않고 보이고 담당자와 열람
 * 전용에게는 보이지 않는다(운영 측 답변 2026-10-30 3번).
 *
 * 조회 범위와 처리 범위를 따로 담는다. 조직 범위 열람 전용의 조직도 조회 범위에는
 * 들어가야 하는데, 그 하나만 보고 처리까지 허용하면 열람 전용이 리더 확인을 하게 된다.
 *
 * @param allOrgUnits   폐쇄를 포함해 전부. 관리자
 * @param nonClosedAll  폐쇄를 뺀 전부. 전체 범위 열람 전용
 * @param orgUnitIds    이 조직들의 과정을 조회한다. 리더와 조직 범위 열람 전용
 * @param closedOrgUnits 폐쇄 조직의 과정 전부. 리더 역할이 하나라도 있으면 참이다
 * @param assigned      배정된 과정. 담당자. 폐쇄 조직은 여기서도 빠진다
 * @param leaderOrgUnitIds 내가 리더인 조직. 조회가 아니라 처리(확인·취소) 판정에 쓴다
 */
public record CourseScope(boolean allOrgUnits, boolean nonClosedAll, Set<Long> orgUnitIds,
                          boolean closedOrgUnits, boolean assigned,
                          Set<Long> leaderOrgUnitIds) {

    /**
     * 그 과정에 처리를 걸 수 있는 조직인지. 조회 범위보다 좁다.
     *
     * 열람 전용의 조직도 orgUnitIds에 들어가므로, 그것만 보면 확인까지 통과한다.
     * 조회는 orgUnitIds로 판정하고 처리는 이쪽으로 판정한다.
     */
    public boolean canActOn(Long orgUnitId) {
        return allOrgUnits || leaderOrgUnitIds.contains(orgUnitId);
    }

    /** 그 사업에서 볼 수 있는 과정이 하나도 없다. */
    public boolean isEmpty() {
        return !allOrgUnits && !nonClosedAll && orgUnitIds.isEmpty()
                && !closedOrgUnits && !assigned;
    }
}