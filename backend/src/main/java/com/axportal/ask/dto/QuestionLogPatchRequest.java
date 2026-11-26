package com.axportal.ask.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * NLP11 질문 기록 처리. 명세 {status, resolution?, linkedIntentId?, version}이다.
 *
 * status와 version은 필수다. resolution과 linkedIntentId는 null을 보내면 비운다는 뜻이라
 * "안 보냄"과 구분해야 한다. setter가 불렸는지를 따로 기록한다. Q&A 수정(NLP09)과 같은
 * 방식이다.
 */
@Getter
@Setter
public class QuestionLogPatchRequest {

    @NotNull
    @Pattern(regexp = "OPEN|RESOLVED", message = "OPEN 또는 RESOLVED여야 합니다.")
    private String status;

    @NotNull
    private Integer version;

    // ----- 명시 null로 비울 수 있는 두 필드 -----

    @Size(max = 2000)
    @Pattern(regexp = "(?s).*\\S.*", message = "공백만 보낼 수 없습니다.")
    private String resolution;
    private boolean resolutionPresent;

    private String linkedIntentId;
    private boolean linkedIntentIdPresent;

    public void setResolution(String resolution) {
        this.resolution = resolution;
        this.resolutionPresent = true;
    }

    public void setLinkedIntentId(String linkedIntentId) {
        this.linkedIntentId = linkedIntentId;
        this.linkedIntentIdPresent = true;
    }
}
