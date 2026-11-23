package com.axportal.template.dto;

import com.axportal.template.domain.TemplateBase;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/**
 * TPL04 템플릿 수정.
 *
 * 보내지 않은 필드는 그대로 둔다. 다섯 필드는 "안 보냄"과 "null"이 다른 뜻이라
 * setter가 불렸는지를 따로 기록한다. Jackson은 JSON에 키가 있을 때만 setter를
 * 부르므로, 불렸다는 것이 곧 "보냈다"는 뜻이다.
 *
 * 명세 TPL04: performer/system은 명시 null로 해제 가능.
 * offsetLong·offsetShort는 null이면 기본 offset을 쓰고, documentId는 null이면
 * 문서 연결을 끊는다. 셋 다 비우는 것이 의미 있는 동작이다.
 *
 * 나머지는 가를 필요가 없다. name·stage·areaId·base·offset은 DB가 NOT NULL이고
 * tags는 빈 배열이, needsReview·active는 false가 "비움"에 해당한다.
 *
 * 분류(LST04·LST06)는 null을 "유지"로만 쓴다. 그쪽은 모든 필드가 NOT NULL이라
 * 비우는 동작 자체가 없어 구분할 이유가 없었다.
 *
 * businessId와 key는 바꿀 수 없다. 가져오기가 그 둘로 기존 행을 찾는다.
 */
@Getter
@Setter
public class TemplatePatchRequest {

    /**
     * 보내지 않으면 그대로 둔다. 다만 공백만 보내는 것은 막는다.
     *
     * trim하면 빈 문자열이 되는데 DB가 NOT NULL이라 저장은 되고 제목 없는 템플릿이
     * 남는다. 등록은 @NotBlank로 막고 있어 규칙을 맞춘다(명세 1.1).
     */
    @Size(max = 200)
    @Pattern(regexp = "(?s).*\\S.*", message = "공백만 보낼 수 없습니다.")
    private String name;

    @Size(max = 100)
    @Pattern(regexp = "(?s).*\\S.*", message = "공백만 보낼 수 없습니다.")
    private String stage;

    private String areaId;

    private List<@Size(max = 100) String> tags;

    private TemplateBase base;

    @Min(-3660)
    @Max(3660)
    private Integer offset;

    private Boolean needsReview;

    private Boolean active;

    @NotNull
    private Integer version;

    // ----- 명시 null로 해제할 수 있는 다섯 필드 -----

    @Min(-3660)
    @Max(3660)
    private Integer offsetLong;
    private boolean offsetLongPresent;

    @Min(-3660)
    @Max(3660)
    private Integer offsetShort;
    private boolean offsetShortPresent;

    @Size(max = 200)
    private String performer;
    private boolean performerPresent;

    @Size(max = 200)
    private String system;
    private boolean systemPresent;

    private String documentId;
    private boolean documentIdPresent;

    public void setOffsetLong(Integer offsetLong) {
        this.offsetLong = offsetLong;
        this.offsetLongPresent = true;
    }

    public void setOffsetShort(Integer offsetShort) {
        this.offsetShort = offsetShort;
        this.offsetShortPresent = true;
    }

    public void setPerformer(String performer) {
        this.performer = performer;
        this.performerPresent = true;
    }

    public void setSystem(String system) {
        this.system = system;
        this.systemPresent = true;
    }

    public void setDocumentId(String documentId) {
        this.documentId = documentId;
        this.documentIdPresent = true;
    }
}