package com.axportal.lookup;

import com.axportal.common.security.UserPrincipal;
import com.axportal.lookup.dto.BusinessItemsResponse;
import com.axportal.lookup.dto.LookupItemsResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class LookupController {

    private final LookupService lookupService;

    /** LST01. 내가 접근할 수 있는 사업. */
    @GetMapping("/businesses")
    public BusinessItemsResponse businesses(@AuthenticationPrincipal UserPrincipal principal) {
        return lookupService.listBusinesses(principal.userId());
    }

    /** LST02. kind = areas | org-units | document-types */
    @GetMapping("/lists/{kind}")
    public LookupItemsResponse lists(@AuthenticationPrincipal UserPrincipal principal,
                                     @PathVariable String kind,
                                     @RequestParam String businessId,
                                     @RequestParam(required = false) Boolean active) {
        return lookupService.listLookups(principal.userId(), kind, businessId, active);
    }
}