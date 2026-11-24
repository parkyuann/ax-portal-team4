package com.axportal.common.audit;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * 저장된 감사 기록의 changes(문자열 맵)를 명세의 [{field, before, after}]로 바꾼다.
 *
 * 저장 방식이 여러 가지라 규칙으로 푼다. 이전 값이 없는 기록은 before를 null로 둔다.
 *
 * - fields: "a,b"처럼 바뀐 필드 이름 목록이다. 이름마다 before와 after 없이 한 항목이다.
 * - xBefore와 xAfter, oldX와 newX: 짝이면 field가 x인 한 항목으로 합친다.
 * - 그 밖의 키: field가 키이고 after가 값이다.
 *
 * 응답은 키 이름순으로 고정한다. 저장한 맵의 순서는 믿을 수 없다.
 * 토큰, 비밀번호, 웹훅 주소처럼 보이는 필드는 값을 가린다. 지금 저장하는 값에는 없지만
 * 명세가 응답에서 제외하라고 한 것이라 앞으로 추가될 때를 위해 막아 둔다.
 */
public final class AuditChangeMapper {

    private static final List<String> SENSITIVE_WORDS =
            List.of("token", "password", "secret", "webhook", "apikey");
    private static final String MASK = "***";
    private static final String BEFORE = "Before";
    private static final String AFTER = "After";

    private AuditChangeMapper() {
    }

    public static List<AuditChange> toChanges(Map<String, String> stored) {
        if (stored == null || stored.isEmpty()) {
            return List.of();
        }
        Map<String, String> rest = new TreeMap<>(stored);
        List<AuditChange> result = new ArrayList<>();

        String fields = rest.remove("fields");
        if (fields != null) {
            for (String name : fields.split(",")) {
                if (!name.isBlank()) {
                    result.add(change(name.trim(), null, null));
                }
            }
        }

        // xBefore, xAfter
        for (String key : new ArrayList<>(rest.keySet())) {
            if (!key.endsWith(BEFORE) || key.length() == BEFORE.length()) {
                continue;
            }
            String base = key.substring(0, key.length() - BEFORE.length());
            if (rest.containsKey(base + AFTER)) {
                result.add(change(base, rest.remove(key), rest.remove(base + AFTER)));
            }
        }

        // oldX, newX
        for (String key : new ArrayList<>(rest.keySet())) {
            if (!key.startsWith("old") || key.length() <= 3
                    || !Character.isUpperCase(key.charAt(3))) {
                continue;
            }
            String suffix = key.substring(3);
            if (rest.containsKey("new" + suffix)) {
                String field = Character.toLowerCase(suffix.charAt(0)) + suffix.substring(1);
                result.add(change(field, rest.remove(key), rest.remove("new" + suffix)));
            }
        }

        rest.forEach((key, value) -> result.add(change(key, null, value)));
        return result;
    }

    private static AuditChange change(String field, String before, String after) {
        if (isSensitive(field)) {
            return new AuditChange(field,
                    before == null ? null : MASK,
                    after == null ? null : MASK);
        }
        return new AuditChange(field, before, after);
    }

    private static boolean isSensitive(String field) {
        String lower = field.toLowerCase(Locale.ROOT);
        return SENSITIVE_WORDS.stream().anyMatch(lower::contains);
    }
}
