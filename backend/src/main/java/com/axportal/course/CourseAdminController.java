package com.axportal.course;

import com.axportal.common.security.UserPrincipal;
import com.axportal.course.dto.CourseCreateResponse;
import com.axportal.course.dto.CoursePatchRequest;
import com.axportal.course.dto.CourseUpdateResponse;
import com.axportal.course.dto.CourseWriteRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * CRS03 과정 등록. 관리자 전용이다.
 *
 * 경로가 /api/admin으로 시작하지만 SecurityConfig는 anyRequest().authenticated()만
 * 걸어 접두사로 관리자를 가려내지 않는다. 그래서 서비스에서 직접 검사한다.
 */
@RestController
@RequestMapping("/api/admin/courses")
@RequiredArgsConstructor
public class CourseAdminController {

    private final CourseAdminService courseAdminService;

    /** CRS03. 과정과 할 일 생성이 한 트랜잭션이다. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CourseCreateResponse create(@AuthenticationPrincipal UserPrincipal principal,
                                       @Valid @RequestBody CourseWriteRequest request) {
        return courseAdminService.create(principal.userId(), request);
    }

    /** CRS04. 기간이 바뀌면 미완료 할 일의 마감만 다시 계산한다. */
    @PatchMapping("/{courseId}")
    public CourseUpdateResponse update(@AuthenticationPrincipal UserPrincipal principal,
                                       @PathVariable String courseId,
                                       @Valid @RequestBody CoursePatchRequest request) {
        return courseAdminService.update(principal.userId(), courseId, request);
    }
}