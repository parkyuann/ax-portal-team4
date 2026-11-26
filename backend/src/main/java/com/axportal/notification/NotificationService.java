package com.axportal.notification;

import com.axportal.common.dto.PageResponse;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.course.CourseRepository;
import com.axportal.course.domain.Course;
import com.axportal.notification.domain.Notification;
import com.axportal.notification.dto.NotificationPageResponse;
import com.axportal.notification.dto.NotificationReadRequest;
import com.axportal.notification.dto.NotificationReadResponse;
import com.axportal.notification.dto.NotificationResponse;
import com.axportal.task.domain.Task;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 알림함 조회(NTF01), 읽음 처리(NTF02)와 알림 생성.
 *
 * 알림 생성은 호출한 쪽의 트랜잭션에 함께 묶인다. 처리가 실패하면 알림도 남지 않는다.
 * 본인 알림만 다루므로 사업 접근 검사는 하지 않는다. businessId는 필터다.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class NotificationService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_READ_IDS = 100;

    private final NotificationRepository notificationRepository;
    private final CourseRepository courseRepository;

    /** NTF01. */
    @Transactional(readOnly = true)
    public NotificationPageResponse list(Long userId, String businessId, boolean unreadOnly,
                                         int page, int size) {
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        Long business = businessId == null ? null : queryId(businessId);

        Page<Notification> found = notificationRepository.search(
                userId, business, unreadOnly, PageRequest.of(page - 1, size));
        long unread = notificationRepository.countUnread(userId, business);

        return NotificationPageResponse.of(found,
                found.getContent().stream().map(NotificationResponse::from).toList(), unread);
    }

    /**
     * NTF02. 같은 요청을 다시 보내도 결과가 같아 멱등 키가 필요 없다.
     * 남의 id나 없는 id는 오류 없이 건수에서 뺀다(존재 여부를 숨긴다).
     */
    public NotificationReadResponse markRead(Long userId, NotificationReadRequest request) {
        boolean hasIds = request.ids() != null;
        boolean all = Boolean.TRUE.equals(request.all());
        if (hasIds == all) {
            throw invalid("ids", "ONE_OF", "ids 또는 all 중 하나만 보내 주세요.");
        }
        OffsetDateTime now = OffsetDateTime.now();

        if (all) {
            Long business = request.businessId() == null ? null : bodyId(request.businessId(), "businessId");
            return new NotificationReadResponse(notificationRepository.markAllRead(userId, business, now));
        }

        if (request.ids().isEmpty() || request.ids().size() > MAX_READ_IDS) {
            throw invalid("ids", "SIZE", "ids는 1개 이상 100개 이하여야 합니다.");
        }
        Set<Long> ids = new LinkedHashSet<>();
        for (String raw : request.ids()) {
            ids.add(bodyId(raw, "ids"));
        }
        return new NotificationReadResponse(notificationRepository.markRead(userId, ids, now));
    }

    /**
     * 내가 완료한 할 일을 리더가 확인했다는 알림. 완료한 사람에게 보낸다.
     * 본인이 확인한 경우(관리자가 직접 완료하고 확인)는 알릴 필요가 없어 만들지 않는다.
     */
    public void notifyApproved(Task task, Long reviewerId) {
        Long completer = task.getCompletedBy();
        if (completer == null || completer.equals(reviewerId)) {
            return;
        }
        String courseName = courseRepository.findById(task.getCourseId())
                .map(Course::getName).orElse(null);
        String description = courseName == null
                ? "리더가 확인했습니다."
                : courseName + " · 리더가 확인했습니다.";
        notificationRepository.save(Notification.of(completer, task.getBusinessId(),
                Notification.Kind.APPROVED, task.getTitle(), description,
                Notification.TargetType.TASK, task.getId()));
    }

    /**
     * 과정 담당으로 새로 배정된 사람에게 보내는 알림. 과정 단위로 한 사람에 한 건이다.
     * 할 일마다 만들면 한 과정에 수백 건이 되어 알림함이 쓸모없어진다.
     * 배정한 사람 본인은 제외한다.
     */
    public void notifyAssigned(Course course, Collection<Long> userIds, Long actorId) {
        for (Long userId : new LinkedHashSet<>(userIds)) {
            if (userId.equals(actorId)) {
                continue;
            }
            notificationRepository.save(Notification.of(userId, course.getBusinessId(),
                    Notification.Kind.ASSIGNED, course.getName(), "담당으로 배정되었습니다.",
                    Notification.TargetType.COURSE, course.getId()));
        }
    }

    private Long queryId(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException | NullPointerException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }

    /** 요청 본문의 id는 422다(명세 1.3). */
    private Long bodyId(String value, String field) {
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException | NullPointerException e) {
            throw invalid(field, "INVALID", "형식을 확인해 주세요.");
        }
    }

    private ApiException invalid(String field, String code, String message) {
        return new ApiException(ErrorCode.VALIDATION_ERROR,
                List.of(new ApiException.FieldError(field, code, message)));
    }
}
