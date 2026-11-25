package com.axportal.course.domain;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 교육 과정. 등록하면 그 사업의 템플릿대로 할 일이 만들어진다(명세 16절 생성).
 *
 * external_key는 운영 측 외부 시스템과 같은 키다. 시스템 전체에서 고유하고, 가져오기가
 * 같은 키를 다시 받으면 새로 만들지 않고 고친다.
 *
 * 삭제 대신 archived_at으로 보관한다. 처리 기록이 있는 과정을 지우면 완료·확인
 * 이력이 끊긴다. 보관 API는 아직 명세에 없어 이 두 컬럼은 지금 쓰이지 않는다.
 */
@Entity
@Table(name = "courses")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Course {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "business_id", nullable = false)
    private Long businessId;

    @Column(name = "external_key", nullable = false, length = 100)
    private String externalKey;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(nullable = false)
    private int capacity;

    /** 기간으로 서버가 정한다(lengthOf). 요청으로 직접 고르지 않는다. */
    @Enumerated(EnumType.STRING)
    @Column(name = "length_type", nullable = false, length = 10)
    private CourseLength lengthType;

    @Column(name = "org_unit_id", nullable = false)
    private Long orgUnitId;

    /** 가져오기로 마지막에 갱신된 시각. 화면에서 직접 등록한 과정은 null이다. */
    @Column(name = "last_imported_at")
    private OffsetDateTime lastImportedAt;

    @Column(name = "archived_at")
    private OffsetDateTime archivedAt;

    @Column(name = "archived_by")
    private Long archivedBy;

    @Version
    @Column(nullable = false)
    private int version = 1;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public static Course create(Long businessId, String externalKey, String name,
                                LocalDate startDate, LocalDate endDate, int capacity,
                                Long orgUnitId) {
        Course course = new Course();
        course.businessId = businessId;
        course.externalKey = externalKey;
        course.name = name;
        course.startDate = startDate;
        course.endDate = endDate;
        course.capacity = capacity;
        course.lengthType = lengthOf(startDate, endDate);
        course.orgUnitId = orgUnitId;
        OffsetDateTime now = OffsetDateTime.now();
        course.createdAt = now;
        course.updatedAt = now;
        return course;
    }

    /** 이 일수 이상이면 장기다(운영 측 질의응답 42번). */
    public static final int LONG_COURSE_DAYS = 180;

    /**
     * 기간으로 길이 구분을 정한다. 시작일과 종료일을 포함한 달력 일수가 180일 이상이면
     * 장기, 미만이면 단기다. 등록·수정·가져오기가 모두 이 함수를 쓴다.
     */
    public static CourseLength lengthOf(LocalDate startDate, LocalDate endDate) {
        long days = ChronoUnit.DAYS.between(startDate, endDate) + 1;
        return days >= LONG_COURSE_DAYS ? CourseLength.LONG : CourseLength.SHORT;
    }

    /** 길이 구분이 LONG이면 템플릿의 offsetLong을 쓴다. */
    public boolean isLongCourse() {
        return lengthType == CourseLength.LONG;
    }

    public boolean isArchived() {
        return archivedAt != null;
    }

    public void rename(String name) {
        this.name = name;
        touch();
    }

    /** 기간 변경. 길이 구분도 새 기간으로 다시 정한다. 미완료 할 일의 마감 재계산은 부르는 쪽이 이어서 한다. */
    public void changeSchedule(LocalDate startDate, LocalDate endDate) {
        this.startDate = startDate;
        this.endDate = endDate;
        this.lengthType = lengthOf(startDate, endDate);
        touch();
    }

    public void changeCapacity(int capacity) {
        this.capacity = capacity;
        touch();
    }

    public void changeOrgUnit(Long orgUnitId) {
        this.orgUnitId = orgUnitId;
        touch();
    }

    /**
     * 이 행이 바뀌었다고 표시한다.
     *
     * 담당자는 course_assignees에 있어, 그것만 고치면 courses 행이 그대로라
     * 낙관적 잠금이 걸리지 않는다. 관리자 둘이 같은 과정의 담당을 동시에 바꿀 때
     * 둘 다 저장에 성공하고 먼저 한 쪽의 변경이 사라진다. 행을 건드려 두면 늦게
     * 저장하는 쪽이 409가 된다.
     */
    public void markUpdated() {
        touch();
    }

    private void touch() {
        this.updatedAt = OffsetDateTime.now();
    }

    /** 가져오기로 만들거나 고친 시각을 남긴다. */
    public void markImported(OffsetDateTime at) {
        this.lastImportedAt = at;
    }
}
