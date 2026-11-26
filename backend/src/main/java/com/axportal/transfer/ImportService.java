package com.axportal.transfer;

import com.axportal.common.dto.PageResponse;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.AdminGuard;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 가져오기 미리보기(IMP01), 조회(IMP02), 취소(IMP04). 적용(IMP03)은 ImportApplyService가 한다.
 *
 * 미리보기는 업무 데이터를 바꾸지 않고 작업과 행만 저장한다. 작업은 만든 사람만 본다.
 * 남의 작업과 없는 작업은 같은 404로 답해 존재 여부를 흘리지 않는다.
 *
 * 파일 문제(비었음, .csv 아님, 10MB 초과, UTF-8 아님, 문법·헤더·행 수)는 422
 * VALIDATION_ERROR다. 프론트 MSW가 그렇게 가정한다.
 */
@Service
@RequiredArgsConstructor
public class ImportService {

    static final Duration TTL = Duration.ofHours(24);
    private static final long MAX_BYTES = 10L * 1024 * 1024;
    private static final int MAX_FILE_NAME = 255;

    private final AdminGuard adminGuard;
    private final ImportJobRepository jobRepository;
    private final ImportRowStore rowStore;
    private final CourseImportPlanner planner;
    private final SettingsImportPlanner settingsPlanner;
    private final Clock clock;

    /** IMP01. */
    @Transactional
    public ImportDtos.JobResponse previewCourses(Long actorId, String dryRun, MultipartFile file) {
        adminGuard.require(actorId);
        if (!"true".equals(dryRun)) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        if (file == null || file.isEmpty()) {
            throw fileError("REQUIRED", "CSV 파일을 선택해 주세요.");
        }
        String fileName = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(".csv")) {
            throw fileError("UNSUPPORTED", "CSV 파일만 올릴 수 있습니다.");
        }
        if (file.getSize() > MAX_BYTES) {
            throw fileError("TOO_LARGE", "CSV 파일은 10MB 이하여야 합니다.");
        }

        String text = decode(file);
        CourseImportPlan plan;
        try {
            plan = planner.plan(actorId, CsvTable.parse(text));
        } catch (CsvFormatException e) {
            throw fileError("INVALID", e.getMessage());
        }

        OffsetDateTime now = OffsetDateTime.now(clock);
        ImportJob job = jobRepository.save(ImportJob.preview(ImportKind.COURSES,
                fileName.length() > MAX_FILE_NAME ? fileName.substring(0, MAX_FILE_NAME) : fileName,
                text, actorId, now, TTL, plan.revision(), plan.added(), plan.changed(),
                plan.unchanged(), plan.error(), plan.warning(), plan.missing().size()));

        List<CourseImportPlan.PlannedRow> all = new ArrayList<>(plan.rows());
        all.addAll(plan.missing());
        rowStore.saveAll(job.getId(), all);
        return ImportDtos.JobResponse.of(job, now);
    }

    /** IMP06. 설정 JSON 미리보기. kind는 templates|lists|settings|intents|qa다. */
    @Transactional
    public ImportDtos.JobResponse previewSettings(Long actorId, String kind, String dryRun,
                                                  MultipartFile file) {
        adminGuard.require(actorId);
        if (!"true".equals(dryRun)) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        ImportKind importKind = parseSettingsKind(kind);
        if (file == null || file.isEmpty()) {
            throw fileError("REQUIRED", "JSON 파일을 선택해 주세요.");
        }
        String fileName = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(".json")) {
            throw fileError("UNSUPPORTED", "JSON 파일만 올릴 수 있습니다. CSV 규격은 협의 중입니다.");
        }
        if (file.getSize() > MAX_BYTES) {
            throw fileError("TOO_LARGE", "파일은 10MB 이하여야 합니다.");
        }

        String text = decode(file);
        SettingsImportPlan plan;
        try {
            plan = settingsPlanner.plan(actorId, importKind, text);
        } catch (SettingsFormatException e) {
            throw fileError("INVALID", e.getMessage());
        }

        OffsetDateTime now = OffsetDateTime.now(clock);
        ImportJob job = jobRepository.save(ImportJob.preview(importKind,
                fileName.length() > MAX_FILE_NAME ? fileName.substring(0, MAX_FILE_NAME) : fileName,
                text, actorId, now, TTL, plan.revision(), plan.added(), plan.changed(),
                plan.unchanged(), plan.error(), plan.warning(), 0));
        rowStore.saveResponses(job.getId(), plan.responses());
        return ImportDtos.JobResponse.of(job, now);
    }

    /** 쿼리 kind는 소문자 그대로 받고, 과정이나 아직 지원하지 않는 값은 400이다. */
    private ImportKind parseSettingsKind(String raw) {
        if (raw != null && raw.equals(raw.toLowerCase(Locale.ROOT))) {
            try {
                ImportKind kind = ImportKind.valueOf(raw.toUpperCase(Locale.ROOT));
                if (kind != ImportKind.COURSES && settingsPlanner.supports(kind)) {
                    return kind;
                }
            } catch (IllegalArgumentException e) {
                // 아래에서 400으로 답한다
            }
        }
        throw new ApiException(ErrorCode.INVALID_QUERY);
    }

    /** IMP02. */
    @Transactional(readOnly = true)
    public ImportDtos.DetailResponse detail(Long actorId, String jobId, Integer page,
                                            Integer size, String rowStatus) {
        adminGuard.require(actorId);
        int pageNumber = page == null ? 1 : page;
        int pageSize = size == null ? 20 : size;
        if (pageNumber < 1 || pageSize < 1 || pageSize > 100) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        ImportRowStatus status = parseRowStatus(rowStatus);

        ImportJob job = owned(actorId, jobId, false);
        ImportRowStore.RowPage found = rowStore.page(job.getId(), status, pageNumber, pageSize);
        int totalPages = (int) Math.ceil(found.total() / (double) pageSize);
        return new ImportDtos.DetailResponse(
                ImportDtos.JobResponse.of(job, OffsetDateTime.now(clock)),
                new PageResponse<>(found.items(), pageNumber, pageSize, found.total(), totalPages));
    }

    /** IMP04. PREVIEW만 취소하고, 이미 취소된 작업에 다시 와도 같은 결과다. */
    @Transactional
    public ImportDtos.JobResponse cancel(Long actorId, String jobId) {
        adminGuard.require(actorId);
        ImportJob job = owned(actorId, jobId, true);
        OffsetDateTime now = OffsetDateTime.now(clock);
        ImportStatus status = job.effectiveStatus(now);
        if (status == ImportStatus.PREVIEW) {
            job.cancel();
            jobRepository.save(job);
        } else if (status != ImportStatus.CANCELLED) {
            throw new ApiException(ErrorCode.INVALID_IMPORT_STATE);
        }
        return ImportDtos.JobResponse.of(job, now);
    }

    private ImportJob owned(Long actorId, String jobId, boolean lock) {
        Long id = parseId(jobId);
        return (lock ? jobRepository.findForUpdate(id) : jobRepository.findById(id))
                .filter(job -> job.getCreatedBy().equals(actorId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }

    /** 경로 형식이 틀리면 400이다. 이 프로젝트의 다른 경로 id와 같은 규칙이다. */
    static Long parseId(String raw) {
        try {
            return Long.valueOf(raw);
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }

    private static ImportRowStatus parseRowStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return ImportRowStatus.valueOf(raw);
        } catch (IllegalArgumentException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }

    private static String decode(MultipartFile file) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(file.getBytes()))
                    .toString();
        } catch (CharacterCodingException e) {
            throw fileError("ENCODING", "UTF-8 파일을 선택해 주세요.");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ApiException fileError(String code, String message) {
        return new ApiException(ErrorCode.VALIDATION_ERROR,
                List.of(new ApiException.FieldError("file", code, message)));
    }
}
