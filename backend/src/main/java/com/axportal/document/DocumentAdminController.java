package com.axportal.document;

import com.axportal.common.security.UserPrincipal;
import com.axportal.document.dto.DocumentPatchRequest;
import com.axportal.document.dto.DocumentResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * DOC04 문서 등록과 DOC05~DOC08. 관리자 전용이다.
 *
 * multipart라 본문 모델을 받지 않고 필드를 하나씩 받는다. @Valid가 걸리지 않으므로
 * 검사는 서비스에서 한다.
 */
@RestController
@RequestMapping("/api/admin/documents")
@RequiredArgsConstructor
public class DocumentAdminController {

    private final DocumentAdminService documentAdminService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DocumentResponse create(@AuthenticationPrincipal UserPrincipal principal,
                                   @RequestParam String businessId,
                                   @RequestParam(required = false) String title,
                                   @RequestParam(required = false) String typeId,
                                   @RequestParam(required = false) String effectiveDate,
                                   @RequestParam(required = false) String sourceType,
                                   @RequestParam(required = false) MultipartFile file,
                                   @RequestParam(required = false) String url) {
        return documentAdminService.create(principal.userId(), businessId, title, typeId,
                effectiveDate, sourceType, file, url);
    }

    /** DOC05. 보내지 않은 필드는 그대로 둔다. 파일 교체는 DOC06이다. */
    @PatchMapping("/{documentId}")
    public DocumentResponse update(@AuthenticationPrincipal UserPrincipal principal,
                                   @PathVariable String documentId,
                                   @Valid @RequestBody DocumentPatchRequest request) {
        return documentAdminService.update(principal.userId(), documentId, request);
    }

    /**
     * DOC06 파일 교체. multipart의 file과 version을 받는다.
     *
     * 새 파일은 색인이 끝나야 사용자에게 보인다. 그전에는 이전 판이 그대로 쓰인다.
     */
    @PutMapping("/{documentId}/file")
    public DocumentResponse replaceFile(@AuthenticationPrincipal UserPrincipal principal,
                                        @PathVariable String documentId,
                                        @RequestParam(required = false) MultipartFile file,
                                        @RequestParam(required = false) String version) {
        return documentAdminService.replaceFile(principal.userId(), documentId, file, version);
    }

    /** DOC07. 참조가 하나라도 있으면 409다. */
    @DeleteMapping("/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal UserPrincipal principal,
                       @PathVariable String documentId,
                       @RequestParam(required = false) String reason) {
        documentAdminService.delete(principal.userId(), documentId, reason);
    }

    /** DOC08. 문서 행은 남고 파일과 색인만 사라진다. 참조가 있어도 부를 수 있다. */
    @DeleteMapping("/{documentId}/file")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeFile(@AuthenticationPrincipal UserPrincipal principal,
                           @PathVariable String documentId,
                           @RequestParam(required = false) String reason) {
        documentAdminService.removeFile(principal.userId(), documentId, reason);
    }
}