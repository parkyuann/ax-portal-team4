package com.axportal.transfer;

import com.axportal.common.audit.AuditLog;
import com.axportal.common.audit.AuditLogRepository;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.course.CourseAdminService;
import com.axportal.course.CourseRepository;
import com.axportal.course.domain.Course;
import com.axportal.course.dto.CoursePatchRequest;
import com.axportal.course.dto.CourseWriteRequest;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 과정 가져오기 적용의 트랜잭션 본체. 멱등 처리는 ImportApplyService가 이 밖에서 한다.
 * 멱등 저장소는 트랜잭션 밖에서 문장마다 커밋돼야 하기 때문이다.
 *
 * 작업 행을 잠가 같은 작업의 동시 적용을 막고, 현재 DB로 계획을 다시 세워 미리보기와 같은지
 * 본다. 다르면 PREVIEW_STALE이다. 같으면 ADD는 CourseAdminService.create, CHANGE는 update를
 * 그대로 불러 검증·할 일 생성·마감 재계산·과정별 감사 기록이 화면 등록과 같게 한다.
 * 한 트랜잭션이라 하나라도 실패하면 전부 되돌아간다.
 */
@Component
@RequiredArgsConstructor
public class CourseImportApplier {

    private final ImportJobRepository jobRepository;
    private final CourseImportPlanner planner;
    private final CourseAdminService courseAdminService;
    private final CourseRepository courseRepository;
    private final AuditLogRepository auditLogRepository;
    private final Clock clock;

    @Transactional
    public ImportDtos.JobResponse apply(Long actorId, Long jobId, boolean skipErrorRows,
                                        String previewRevision) {
        ImportJob job = jobRepository.findForUpdate(jobId)
                .filter(found -> found.getCreatedBy().equals(actorId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        OffsetDateTime now = OffsetDateTime.now(clock);

        ImportStatus status = job.effectiveStatus(now);
        if (status == ImportStatus.APPLIED) {
            // 중복 apply는 기존 결과를 돌려준다(명세 IMP03)
            return ImportDtos.JobResponse.of(job, now);
        }
        if (status != ImportStatus.PREVIEW) {
            throw new ApiException(ErrorCode.INVALID_IMPORT_STATE);
        }
        if (!job.getPreviewRevision().equals(previewRevision)) {
            throw new ApiException(ErrorCode.PREVIEW_STALE);
        }
        // 운영 질의응답 27번: 오류를 모두 고쳐야 전체가 들어간다. 요청의 skipErrorRows는 받기만 하고 쓰지 않는다
        if (job.getErrorCount() > 0) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                    new ApiException.FieldError("file", "HAS_ERRORS",
                            "오류 행이 있어 적용할 수 없습니다. 파일을 고쳐 다시 미리보기를 받아 주세요.")));
        }

        CourseImportPlan plan = planner.plan(actorId, CsvTable.parse(job.getSourceText()));
        if (!plan.revision().equals(job.getPreviewRevision())) {
            throw new ApiException(ErrorCode.PREVIEW_STALE);
        }

        int created = 0;
        int updated = 0;
        for (CourseImportPlan.PlannedRow row : plan.rows()) {
            if (row.status() == ImportRowStatus.ADD) {
                create(actorId, row.write(), now);
                created++;
            } else if (row.status() == ImportRowStatus.CHANGE) {
                update(actorId, row, now);
                updated++;
            }
        }

        job.markApplied(now);
        jobRepository.save(job);
        auditLogRepository.save(AuditLog.of(null, "IMPORT_APPLY", "IMPORT_JOB",
                String.valueOf(job.getId()), actorId, Map.of(
                        "kind", job.getKind().name(),
                        "added", String.valueOf(created),
                        "changed", String.valueOf(updated),
                        "skippedErrors", String.valueOf(plan.error()))));
        return ImportDtos.JobResponse.of(job, now);
    }

    private void create(Long actorId, CourseWriteRequest write, OffsetDateTime now) {
        courseAdminService.create(actorId, write);
        Course course = courseRepository
                .findByBusinessIdAndExternalKey(Long.valueOf(write.businessId()), write.externalKey())
                .orElseThrow(() -> new ApiException(ErrorCode.PREVIEW_STALE));
        course.markImported(now);
    }

    private void update(Long actorId, CourseImportPlan.PlannedRow row, OffsetDateTime now) {
        Course course = courseRepository.findById(row.existingCourseId())
                .orElseThrow(() -> new ApiException(ErrorCode.PREVIEW_STALE));
        CourseWriteRequest write = row.write();
        courseAdminService.update(actorId, String.valueOf(course.getId()), new CoursePatchRequest(
                write.name(), write.startDate(), write.endDate(), write.capacity(),
                write.lengthType(), write.orgUnitId(),
                row.assigneesChanged() ? write.assignees() : null,
                course.getVersion()));
        course.markImported(now);
    }
}
