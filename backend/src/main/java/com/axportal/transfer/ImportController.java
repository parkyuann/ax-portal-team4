package com.axportal.transfer;

import com.axportal.common.security.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 가져오기 IMP01~IMP04. 관리자 전용이며 판정은 서비스에서 한다(SecurityConfig는 경로
 * 접두사로 관리자를 가려내지 않는다).
 */
@RestController
@RequiredArgsConstructor
public class ImportController {

    private final ImportService importService;
    private final ImportApplyService importApplyService;

    /** IMP01. 과정 CSV 미리보기. */
    @PostMapping(value = "/api/admin/courses/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ImportDtos.JobResponse previewCourses(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) String dryRun,
            @RequestParam(required = false) MultipartFile file) {
        return importService.previewCourses(principal.userId(), dryRun, file);
    }

    /** IMP06. 설정 JSON 미리보기. */
    @PostMapping(value = "/api/admin/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ImportDtos.JobResponse previewSettings(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) String kind,
            @RequestParam(required = false) String dryRun,
            @RequestParam(required = false) MultipartFile file) {
        return importService.previewSettings(principal.userId(), kind, dryRun, file);
    }

    /** IMP02. */
    @GetMapping("/api/admin/imports/{jobId}")
    public ImportDtos.DetailResponse detail(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String jobId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String rowStatus) {
        return importService.detail(principal.userId(), jobId, page, size, rowStatus);
    }

    /** IMP03. */
    @PostMapping("/api/admin/imports/{jobId}/apply")
    public ResponseEntity<String> apply(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String jobId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody ImportApplyRequest request) {
        return importApplyService.apply(principal.userId(), jobId, idempotencyKey, request);
    }

    /** IMP04. */
    @PostMapping("/api/admin/imports/{jobId}/cancel")
    public ImportDtos.JobResponse cancel(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String jobId) {
        return importService.cancel(principal.userId(), jobId);
    }
}
