package com.axportal.document;

import com.axportal.common.security.UserPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/document-editions")
@RequiredArgsConstructor
public class DocumentEditionsController {
    private final DocumentEditions editions;

    @GetMapping
    public List<DocumentEditions.Family> list(@AuthenticationPrincipal UserPrincipal principal,
                                               @RequestParam String businessId) {
        return editions.list(principal.userId(), businessId);
    }

    @PutMapping
    public DocumentEditions.Family save(@AuthenticationPrincipal UserPrincipal principal,
                                        @Valid @RequestBody DocumentEditions.Save request) {
        return editions.save(principal.userId(), request);
    }
}
