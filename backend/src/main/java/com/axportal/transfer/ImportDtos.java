package com.axportal.transfer;

import com.axportal.common.dto.PageResponse;
import java.time.OffsetDateTime;
import java.util.List;

/** 가져오기 API 응답 모양(명세 ImportJob, ImportRow). */
public final class ImportDtos {

    private ImportDtos() {
    }

    public record Issue(String field, String code, String message) {
    }

    public record Change(String field, Object before, Object after) {
    }

    /** 영역별 담당자. 비교와 응답에서 id 순서로 정렬해 쓴다. */
    public record Assignee(String areaId, List<String> userIds) {
    }

    public record Counts(int added, int changed, int unchanged, int error, int warning) {
    }

    public record RowResponse(Integer rowNumber, ImportRowStatus status, String key,
                              List<Change> changes, List<Issue> errors, List<Issue> warnings) {
    }

    public record JobResponse(String id, ImportKind kind, ImportStatus status, String fileName,
                              String createdBy, OffsetDateTime createdAt, OffsetDateTime expiresAt,
                              String previewRevision, Counts counts, int missingCoursesCount,
                              OffsetDateTime appliedAt) {

        public static JobResponse of(ImportJob job, OffsetDateTime now) {
            return new JobResponse(
                    String.valueOf(job.getId()),
                    job.getKind(),
                    job.effectiveStatus(now),
                    job.getFileName(),
                    String.valueOf(job.getCreatedBy()),
                    job.getCreatedAt(),
                    job.getExpiresAt(),
                    job.getPreviewRevision(),
                    new Counts(job.getAddedCount(), job.getChangedCount(), job.getUnchangedCount(),
                            job.getErrorCount(), job.getWarningCount()),
                    job.getMissingCoursesCount(),
                    job.getAppliedAt());
        }
    }

    /** IMP02 응답. */
    public record DetailResponse(JobResponse job, PageResponse<RowResponse> rows) {
    }
}
