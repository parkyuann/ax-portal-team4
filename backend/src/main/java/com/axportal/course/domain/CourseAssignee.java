package com.axportal.course.domain;

import jakarta.persistence.*;
import java.io.Serializable;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 과정의 영역별 담당자. 복합 기본키 (course_id, area_id, user_id).
 *
 * 한 영역에 여러 명을 둘 수 있다(명세 15절 "공동 담당 허용").
 * 할 일을 만들 때 그 할 일의 area_id로 여기를 찾아 task_assignees를 채운다.
 */
@Entity
@Table(name = "course_assignees")
@IdClass(CourseAssignee.Pk.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CourseAssignee {

    @Id
    @Column(name = "course_id")
    private Long courseId;

    @Id
    @Column(name = "area_id")
    private Long areaId;

    @Id
    @Column(name = "user_id")
    private Long userId;

    public static CourseAssignee of(Long courseId, Long areaId, Long userId) {
        CourseAssignee assignee = new CourseAssignee();
        assignee.courseId = courseId;
        assignee.areaId = areaId;
        assignee.userId = userId;
        return assignee;
    }

    @EqualsAndHashCode
    @NoArgsConstructor
    public static class Pk implements Serializable {
        private Long courseId;
        private Long areaId;
        private Long userId;
    }
}