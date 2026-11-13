package com.axportal.user.dto;

import com.axportal.user.domain.UserStatus;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/**
 * USR04 관리자의 사용자 수정 요청.
 *
 * PATCH라 보내지 않은 필드는 그대로 두어야 한다. 레코드로 만들면 "키가 없음"과
 * "null을 보냄"이 둘 다 null로 들어와 구분할 수 없다. Jackson은 JSON에 키가
 * 있을 때만 setter를 부르므로, setter가 불렸는지로 가른다.
 *
 * 구분이 필요한 것은 orgUnitId 하나다. null이 "소속을 비운다"는 뜻이기 때문이다.
 * 비우는 일은 실제로 있다. 관리자는 특정 조직에 속하지 않는 게 자연스럽다.
 *
 * 나머지 셋은 가를 필요가 없다.
 *   status   null을 보낼 이유가 없다
 *   areaIds  빈 배열이 "전부 해제"다
 *   roles    빈 배열이 "전부 해제"다
 */
@Getter
@Setter
public class AdminUserUpdateRequest {

    private UserStatus status;
    private List<String> areaIds;
    private List<RoleAssignmentInput> roles;

    @NotNull
    private Integer version;

    private String orgUnitId;

    /** 세터가 불렸는지. 롬복이 아니라 아래 세터가 직접 세운다. */
    private boolean orgUnitIdPresent;

    /** 불렸다는 것이 곧 "키가 있었다"는 뜻이다. 값이 null이어도 마찬가지다. */
    public void setOrgUnitId(String orgUnitId) {
        this.orgUnitId = orgUnitId;
        this.orgUnitIdPresent = true;
    }
}