package com.axportal.task.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * TSK04 완료.
 *
 * memo는 선택이다. 명세 요청이 {memo, version}이고 메모를 필수로 적어 둔 곳은
 * 취소(TSK05)뿐이다. 길이 제한은 취소와 같은 1,000자로 맞췄다.
 */
public record TaskCompleteRequest(
        @Size(max = 1000) String memo,
        @NotNull Integer version) {
}