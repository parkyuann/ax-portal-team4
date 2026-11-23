package com.axportal.course;

import com.axportal.common.dto.PageResponse;
import com.axportal.common.security.UserPrincipal;
import com.axportal.course.dto.CourseResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * CRS01 목록과 CRS02 상세. 활성 세션이면 부를 수 있고 보이는 범위가 역할마다 다르다.
 *
 * 관리자 전용인 등록·수정은 /api/admin/courses에 따로 있다.
 */
@RestController
@RequestMapping("/api/courses")
@RequiredArgsConstructor
public class CourseController {

    private final CourseQueryService courseQueryService;

    /** CRS01. businessId는 필수다. */
    @GetMapping
    public PageResponse<CourseResponse> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam String businessId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String orgUnitId,
            @RequestParam(required = false) String areaId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return courseQueryService.list(principal.userId(), businessId, q,
                orgUnitId, areaId, status, page, size);
    }

    /** CRS02. 경로로 직접 들어와도 범위를 검사한다. */
    @GetMapping("/{courseId}")
    public CourseResponse get(@AuthenticationPrincipal UserPrincipal principal,
                              @PathVariable String courseId) {
        return courseQueryService.get(principal.userId(), courseId);
    }
}