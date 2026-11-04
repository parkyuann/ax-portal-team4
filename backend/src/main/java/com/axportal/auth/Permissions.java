package com.axportal.auth;

import com.axportal.user.domain.Role;
import com.axportal.user.domain.UserRole;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 명세 15절 UserContext.permissions.
 * 화면에서 버튼을 보일지 판단하는 용도이며, 서버 권한 검사를 대체하지 않는다.
 */
public final class Permissions {

    private Permissions() {
    }

    public static List<String> of(List<UserRole> roles) {
        Set<String> result = new LinkedHashSet<>();
        for (UserRole userRole : roles) {
            result.addAll(forRole(userRole.getRole()));
        }
        return List.copyOf(result);
    }

    private static List<String> forRole(Role role) {
        return switch (role) {
            case ASSIGNEE -> List.of("course:read", "task:read", "task:complete", "task:cancel");
            case LEADER -> List.of("course:read", "task:read", "task:review", "user:approve");
            case ADMIN -> List.of("course:read", "course:write", "task:read", "task:review",
                    "template:write", "user:approve", "user:manage",
                    "document:write", "knowledge:write", "settings:write");
            case VIEWER -> List.of("course:read", "task:read");
        };
    }
}