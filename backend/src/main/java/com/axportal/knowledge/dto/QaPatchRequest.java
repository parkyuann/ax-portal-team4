package com.axportal.knowledge.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

/**
 * NLP09 Q&A 수정. 명세 QAPatch + version이다.
 *
 * 보내지 않은 필드는 그대로 둔다. documentId와 page는 null을 보내면 해제하는 뜻이라
 * "안 보냄"과 구분해야 한다. setter가 불렸는지를 따로 기록한다. Jackson은 JSON에 키가
 * 있을 때만 setter를 부른다. 템플릿 수정(TPL04)과 같은 방식이다.
 *
 * businessId와 key는 받지 않는다. 가져오기가 그 둘로 기존 행을 찾는다.
 */
@Getter
@Setter
public class QaPatchRequest {

    @Size(max = 1000)
    @Pattern(regexp = "(?s).*\\S.*", message = "공백만 보낼 수 없습니다.")
    private String question;

    @Pattern(regexp = "(?s).*\\S.*", message = "공백만 보낼 수 없습니다.")
    private String answer;

    private Boolean active;

    @NotNull
    private Integer version;

    // ----- 명시 null로 해제할 수 있는 두 필드 -----

    private String documentId;
    private boolean documentIdPresent;

    @Min(1)
    private Integer page;
    private boolean pagePresent;

    public void setDocumentId(String documentId) {
        this.documentId = documentId;
        this.documentIdPresent = true;
    }

    public void setPage(Integer page) {
        this.page = page;
        this.pagePresent = true;
    }
}
