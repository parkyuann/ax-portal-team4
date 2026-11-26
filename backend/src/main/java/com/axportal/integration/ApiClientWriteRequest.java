package com.axportal.integration;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * OPS07 요청. scope는 READ만 받는다. 쓰기 scope 발급은 이번 필수 범위가 아니다(명세 OPS07).
 */
public record ApiClientWriteRequest(
        @NotBlank @Size(max = 200) String name,
        @NotNull @Pattern(regexp = "READ") String scope,
        @NotEmpty @Size(max = 100) List<@NotBlank String> businessIds) {
}
