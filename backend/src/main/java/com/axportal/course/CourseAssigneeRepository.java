package com.axportal.course;

import com.axportal.course.domain.CourseAssignee;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CourseAssigneeRepository
        extends JpaRepository<CourseAssignee, CourseAssignee.Pk> {

    List<CourseAssignee> findByCourseId(Long courseId);

    /** 목록 조립용. 과정마다 조회하지 않도록 한 페이지분을 한 번에 읽는다. */
    List<CourseAssignee> findByCourseIdIn(Collection<Long> courseIds);

    /** 한 사람이 그 과정에 배정된 영역들. 담당자의 다른 영역 열람 판정에 쓴다. */
    List<CourseAssignee> findByCourseIdAndUserId(Long courseId, Long userId);

    /** 배정은 통째로 갈아 끼운다(명세 CoursePatch "전체 영역 배정 스냅샷 교체"). */
    void deleteByCourseId(Long courseId);
}