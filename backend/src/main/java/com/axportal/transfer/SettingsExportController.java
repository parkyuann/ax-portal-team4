package com.axportal.transfer;

import com.axportal.common.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** IMP05 설정 내보내기. 관리자 전용이고 파일로 내려받는다. */
@RestController
@RequestMapping("/api/admin/export")
@RequiredArgsConstructor
public class SettingsExportController {

    private final SettingsExportService settingsExportService;

    @GetMapping
    public ResponseEntity<ExportBundle> export(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) String kind,
            @RequestParam(required = false) String businessId) {
        ExportBundle bundle = settingsExportService.export(principal.userId(), kind, businessId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("settings-" + bundle.kind() + ".json").build().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .body(bundle);
    }
}
