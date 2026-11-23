package com.axportal.course;

import java.util.Set;

/**
 * 한 사람이 그 사업에서 볼 수 있는 과정의 범위.
 *
 * 역할을 훑어 접은 값이다. 한 사람이 역할을 여럿 가질 수 있어 합집합이고,
 * 하나라도 걸리면 보인다(운영 측 질의응답 16번: 두 역할을 가지면 범위를 합친다).
 *
 * 폐쇄 조직(org_units.is_public)은 운영이 끝나 기록 열람용으로 남긴 조직이다.
 * 관리자와 리더에게는 조직을 가리지 않고 보이고 담당자와 열람 전용에게는 보이지 않는다.
 * 리더는 다른 조직이어도 확인까지 한다(질의응답 15번).
 *
 * 조회 범위와 처리 범위를 따로 담는다. 영역 리더의 소속 조직은 조회 범위에만 들어간다.
 * 같은 조직의 다른 영역은 보기만 하기 때문이다(질의응답 16번).
 *
 * @param allOrgUnits      폐쇄를 포함해 전부. 관리자
 * @param nonClosedAll     폐쇄를 뺀 전부. 전체 범위 열람 전용
 * @param orgUnitIds       이 조직들의 과정을 조회한다. 조직 리더, 영역 리더의 소속 조직, 조직 범위 열람 전용
 * @param closedOrgUnits   폐쇄 조직의 과정 전부를 조회·처리한다. 리더 역할이 하나라도 있으면 참이다
 * @param assigned         배정된 과정. 담당자. 폐쇄 조직은 여기서도 빠진다
 * @param leaderOrgUnitIds 내가 조직 리더인 조직. 처리(확인·취소) 판정에 쓴다
 * @param leaderAreaIds    내가 영역 리더인 영역. 조직과 관계없이 그 영역의 할 일을 조회·처리한다
 */
public record CourseScope(boolean allOrgUnits, boolean nonClosedAll, Set<Long> orgUnitIds,
                          boolean closedOrgUnits, boolean assigned,
                          Set<Long> leaderOrgUnitIds, Set<Long> leaderAreaIds) {

    /**
     * 그 할 일에 처리(확인, 남의 완료 취소)를 걸 수 있는지. 조회 범위보다 좁다.
     *
     * 열람 전용의 조직과 영역 리더의 소속 조직도 orgUnitIds에 들어가므로, 그것만 보면
     * 처리까지 통과한다. 조회는 orgUnitIds로, 처리는 이쪽으로 판정한다.
     *
     * @param orgUnitId 과정의 조직
     * @param areaId    할 일의 영역
     * @param closedOrgUnit 과정의 조직이 폐쇄 조직인지
     */
    public boolean canActOn(Long orgUnitId, Long areaId, boolean closedOrgUnit) {
        return allOrgUnits
                || leaderOrgUnitIds.contains(orgUnitId)
                || leaderAreaIds.contains(areaId)
                || (closedOrgUnit && closedOrgUnits);
    }

    /** 폐쇄 조직 과정을 볼 수 있는지. 관리자와 리더. 담당자 목록·홈(TSK01, HOM01)이 쓴다. */
    public boolean closedVisible() {
        return allOrgUnits || closedOrgUnits;
    }

    /** 그 사업에서 볼 수 있는 과정이 하나도 없다. */
    public boolean isEmpty() {
        return !allOrgUnits && !nonClosedAll && orgUnitIds.isEmpty()
                && !closedOrgUnits && !assigned && leaderAreaIds.isEmpty();
    }
}
