package com.axportal.home;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/** 담당자 홈의 집계에 필요한 값만 읽은 행. 엔티티 전체를 읽지 않으려는 것이다. */
public record MyTaskRow(Long courseId, LocalDate dueDate, OffsetDateTime completedAt) {

    public boolean done() {
        return completedAt != null;
    }
}