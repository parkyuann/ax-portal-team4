package com.axportal.lookup;

import com.axportal.common.security.UserPrincipal;
import com.axportal.lookup.dto.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class LookupAdminController {

    private final LookupAdminService lookupAdminService;

    /** LST03. 사업 등록. */
    @PostMapping("/businesses")
    @ResponseStatus(HttpStatus.CREATED)
    public BusinessResponse createBusiness(@AuthenticationPrincipal UserPrincipal principal,
                                           @Valid @RequestBody BusinessWriteRequest request) {
        return lookupAdminService.createBusiness(principal.userId(), request);
    }

    /** LST04. 사업 수정. 삭제 대신 active=false로 내린다. */
    @PatchMapping("/businesses/{id}")
    public BusinessResponse patchBusiness(@AuthenticationPrincipal UserPrincipal principal,
                                          @PathVariable String id,
                                          @Valid @RequestBody BusinessPatchRequest request) {
        return lookupAdminService.patchBusiness(principal.userId(), id, request);
    }

    /** LST05. 분류 등록. kind = areas | org-units | document-types */
    @PostMapping("/lists/{kind}")
    @ResponseStatus(HttpStatus.CREATED)
    public LookupResponse createLookup(@AuthenticationPrincipal UserPrincipal principal,
                                       @PathVariable String kind,
                                       @Valid @RequestBody LookupWriteRequest request) {
        return lookupAdminService.createLookup(principal.userId(), kind, request);
    }

    /** LST06. 분류 수정. */
    @PatchMapping("/lists/{kind}/{id}")
    public LookupResponse patchLookup(@AuthenticationPrincipal UserPrincipal principal,
                                      @PathVariable String kind,
                                      @PathVariable String id,
                                      @Valid @RequestBody LookupPatchRequest request) {
        return lookupAdminService.patchLookup(principal.userId(), kind, id, request);
    }
}