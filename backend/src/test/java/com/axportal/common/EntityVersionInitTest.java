package com.axportal.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 이슈 #98. 낙관적 락 version은 DB 기본값(DEFAULT 1)에 맞춰 1에서 시작한다.
 * Hibernate는 0 이상의 값을 덮어쓰지 않아서 초기값을 엔티티에서 정해야 한다.
 */
class EntityVersionInitTest {

    private static final List<String> ENTITIES = List.of(
            "course.domain.Course",
            "ask.domain.QuestionLog",
            "template.domain.TaskTemplate",
            "lookup.domain.OrgUnit",
            "lookup.domain.Area",
            "lookup.domain.DocumentType",
            "lookup.domain.Business",
            "user.domain.SignupApplication",
            "user.domain.User",
            "document.domain.Document",
            "knowledge.domain.QaItem",
            "knowledge.domain.IntentExample",
            "knowledge.domain.Intent",
            "task.domain.Task");

    @Test
    @DisplayName("낙관적 락 엔티티는 모두 version이 1에서 시작한다")
    void version은_1에서_시작한다() throws Exception {
        for (String name : ENTITIES) {
            Class<?> type = Class.forName("com.axportal." + name);
            Constructor<?> constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
            Object entity = constructor.newInstance();
            Field version = type.getDeclaredField("version");
            version.setAccessible(true);
            assertThat(version.getInt(entity)).as(name).isEqualTo(1);
        }
    }
}
