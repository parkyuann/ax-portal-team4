package com.axportal.task.domain;

/**
 * 할 일 상태. DB의 ck_tasks_status 제약과 이름이 같아야 한다.
 *
 * 리더 확인(reviewed_at)은 이 값과 별개다. 확인까지 끝난 할 일도 status는 DONE이다.
 */
public enum TaskStatus {
    TODO,
    DONE
}