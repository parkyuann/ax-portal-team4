package com.axportal.transfer;

import com.axportal.common.audit.AuditLog;
import com.axportal.common.audit.AuditLogRepository;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 설정 가져오기 적용(IMP03)의 트랜잭션 본체. 멱등 처리는 ImportApplyService가 이 밖에서 한다.
 *
 * 과정 가져오기(CourseImportApplier)와 같은 순서다. 작업 행을 잠그고, 상태와 revision을 보고,
 * 현재 DB로 계획을 다시 세워 미리보기와 같은지 확인한 뒤 종류별 처리기가 적용한다.
 * keepKeys는 사용자가 "유지"를 고른 변경 행이다. 변경 행이 아닌 키가 섞여 있으면 거절하고,
 * 건너뛰고 나서 적용할 행이 남지 않으면 422다.
 */
@Component
@RequiredArgsConstructor
public class SettingsImportApplier {

    private final ImportJobRepository jobRepository;
    private final SettingsImportPlanner planner;
    private final AuditLogRepository auditLogRepository;
    private final Clock clock;

    @Transactional
    public ImportDtos.JobResponse apply(Long actorId, Long jobId, ImportApplyRequest request) {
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
        if (!job.getPreviewRevision().equals(request.previewRevision())) {
            throw new ApiException(ErrorCode.PREVIEW_STALE);
        }
        // 운영 질의응답 27번의 원칙을 설정에도 같게 쓴다. 오류를 모두 고쳐야 전체가 들어간다
        if (job.getErrorCount() > 0) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                    new ApiException.FieldError("file", "HAS_ERRORS",
                            "오류 행이 있어 적용할 수 없습니다. 파일을 고쳐 다시 미리보기를 받아 주세요.")));
        }

        SettingsImportPlan plan = planner.plan(actorId, job.getKind(), job.getSourceText());
        if (!plan.revision().equals(job.getPreviewRevision())) {
            throw new ApiException(ErrorCode.PREVIEW_STALE);
        }

        Set<String> keepKeys = checkKeepKeys(plan, request.keepKeys());
        boolean anythingToApply = plan.rows().stream().anyMatch(row ->
                row.status() == ImportRowStatus.ADD
                        || (row.status() == ImportRowStatus.CHANGE && !keepKeys.contains(row.key())));
        if (!anythingToApply) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, List.of(
                    new ApiException.FieldError("keepKeys", "NOTHING_TO_APPLY",
                            "적용할 변경이 없습니다.")));
        }

        SettingsKindHandler.Applied applied =
                planner.handler(job.getKind()).apply(actorId, plan, keepKeys);

        job.markApplied(now);
        jobRepository.save(job);
        auditLogRepository.save(AuditLog.of(null, "IMPORT_APPLY", "IMPORT_JOB",
                String.valueOf(job.getId()), actorId, Map.of(
                        "kind", job.getKind().name(),
                        "added", String.valueOf(applied.added()),
                        "changed", String.valueOf(applied.changed()),
                        "kept", String.valueOf(keepKeys.size()),
                        "skippedErrors", String.valueOf(plan.error()))));
        return ImportDtos.JobResponse.of(job, now);
    }

    /** keepKeys는 이 작업의 변경(CHANGE) 행 키여야 한다. 아니면 선택이 무시되지 않게 거절한다. */
    private static Set<String> checkKeepKeys(SettingsImportPlan plan, List<String> keepKeys) {
        Set<String> changeKeys = plan.rows().stream()
                .filter(row -> row.status() == ImportRowStatus.CHANGE)
                .map(SettingsImportPlan.Row::key)
                .collect(Collectors.toSet());
        Set<String> keep = new LinkedHashSet<>(keepKeys);
        List<ApiException.FieldError> errors = keep.stream()
                .filter(key -> !changeKeys.contains(key))
                .map(key -> new ApiException.FieldError("keepKeys", "NOT_CHANGE",
                        "변경 행의 키가 아닙니다: " + key))
                .toList();
        if (!errors.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, errors);
        }
        return keep;
    }
}
