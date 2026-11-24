package com.axportal.transfer;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Objects;

/**
 * IMP03 요청.
 *
 * keepKeys는 명세에 없는 선택 필드다. 설정 가져오기 미리보기에서 사용자가 "유지"를 고른
 * 변경(CHANGE) 행의 키이고, 그 행은 적용하지 않고 현재 값을 그대로 둔다.
 */
public record ImportApplyRequest(
        @NotNull Boolean skipErrorRows,
        @NotBlank String previewRevision,
        List<String> keepKeys) {

    public ImportApplyRequest {
        keepKeys = keepKeys == null
                ? List.of()
                : keepKeys.stream().filter(Objects::nonNull).distinct().toList();
    }
}
