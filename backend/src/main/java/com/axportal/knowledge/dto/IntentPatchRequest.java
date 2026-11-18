package com.axportal.knowledge.dto;

import com.axportal.knowledge.domain.IntentTargetType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * NLP03 의도 수정. 명세 IntentPatch + version이다.
 *
 * 보내지 않은 필드는 그대로 둔다. 비울 수 있는 필드가 없어 명시 null은 생략과 같다.
 * businessId와 key는 받지 않는다.
 *
 * targetType을 바꾸려면 targetKey를 함께 보내야 한다(명세 12절).
 */
public record IntentPatchRequest(
        @Size(max = 200)
        @Pattern(regexp = "(?s).*\\S.*", message = "공백만 보낼 수 없습니다.")
        String name,
        IntentTargetType targetType,
        @Size(max = 500) String targetKey,
        Boolean active,
        @NotNull Integer version) {
}