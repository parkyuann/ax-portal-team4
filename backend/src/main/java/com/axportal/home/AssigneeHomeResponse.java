package com.axportal.home;

import java.util.List;

/** HOM01 응답. 할 일 전체는 TSK01로 페이지 조회하고 여기서는 숫자만 준다. */
public record AssigneeHomeResponse(Counts counts, List<CourseSummary> courses) {

    /** 완료하지 않은 할 일의 마감 상태별 건수. 마감 없는 상시 업무는 noDue다. */
    public record Counts(int overdue, int dueSoon, int dueWithin7Days, int noDue) {
    }

    /** 과정별 진행. 마감 없는 상시 업무는 진행률에서 뺀다. */
    public record CourseSummary(String id, String name, int total, int done, int overdue) {
    }
}