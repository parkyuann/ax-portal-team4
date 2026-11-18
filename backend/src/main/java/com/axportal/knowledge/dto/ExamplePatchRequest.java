package com.axportal.knowledge.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * NLP06 예시 수정. 명세 {question?, active?, version}이다.
 *
 * 보내지 않은 필드는 그대로 둔다. 비울 수 있는 필드가 없어 명시 null은 생략과 같다.
 * 의도는 바꿀 수 없다. 예시를 다른 의도로 옮기려면 새로 만들고 이쪽을 내린다.
 */
public record ExamplePatchRequest(
        @Size(max = 1000)
        @Pattern(regexp = "(?s).*\\S.*", message = "공백만 보낼 수 없습니다.")
        String question,
        Boolean active,
        @NotNull Integer version) {
}