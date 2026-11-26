package com.axportal.notification;

import com.axportal.common.security.UserPrincipal;
import com.axportal.notification.dto.NotificationPageResponse;
import com.axportal.notification.dto.NotificationReadRequest;
import com.axportal.notification.dto.NotificationReadResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 알림함 NTF01 조회, NTF02 읽음 처리. 로그인한 본인의 알림만 다룬다. */
@RestController
@RequestMapping("/api/me/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    /** NTF01. */
    @GetMapping
    public NotificationPageResponse list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) String businessId,
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return notificationService.list(principal.userId(), businessId, unreadOnly, page, size);
    }

    /** NTF02. */
    @PostMapping("/read")
    public NotificationReadResponse read(@AuthenticationPrincipal UserPrincipal principal,
                                         @RequestBody NotificationReadRequest request) {
        return notificationService.markRead(principal.userId(), request);
    }
}
