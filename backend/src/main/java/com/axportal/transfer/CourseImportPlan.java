package com.axportal.transfer;

import com.axportal.course.dto.CourseWriteRequest;
import java.util.List;

/**
 * 과정 CSV를 현재 DB와 견줘 만든 계획. 미리보기가 저장하고 적용이 같은 방식으로 다시 만든다.
 *
 * revision은 행별 판정과 맞춰 본 기존 과정의 version, 누락 과정으로 만든 해시다. 미리보기 뒤에
 * 계획에 영향을 주는 변경이 생기면 값이 달라져 적용이 PREVIEW_STALE로 막힌다.
 */
public record CourseImportPlan(List<PlannedRow> rows, List<PlannedRow> missing,
                               int added, int changed, int unchanged, int error, int warning,
                               String revision) {

    /**
     * @param write              ADD·CHANGE 행의 적용 값. 그 밖의 행은 null이다
     * @param existingCourseId   CHANGE·UNCHANGED·MISSING 행의 기존 과정 id
     * @param assigneesChanged   CHANGE 행에서 담당자 배정이 달라졌는지
     */
    public record PlannedRow(Integer rowNumber, ImportRowStatus status, String key,
                             List<ImportDtos.Change> changes, List<ImportDtos.Issue> errors,
                             List<ImportDtos.Issue> warnings, CourseWriteRequest write,
                             Long existingCourseId, boolean assigneesChanged) {
    }
}
