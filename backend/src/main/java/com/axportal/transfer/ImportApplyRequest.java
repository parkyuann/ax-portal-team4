package com.axportal.transfer;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** IMP03 요청. */
public record ImportApplyRequest(
        @NotNull Boolean skipErrorRows,
        @NotBlank String previewRevision) {
}
