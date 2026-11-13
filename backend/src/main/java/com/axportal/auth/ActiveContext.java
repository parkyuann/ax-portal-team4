package com.axportal.auth;

import java.io.Serializable;

/**
 * 사용자가 고른 활성 사업·역할(AUTH07).
 *
 * 세션에 담기므로 Serializable이다.
 *
 * roleAssignmentId가 null인 것은 "역할 없이 그 사업을 본다"는 선택이다.
 * 접근 가능한 사업은 역할에서만 오지 않는다. 소속 조직이나 담당 영역이 그 사업에
 * 있으면 역할이 없어도 목록에 들어오므로, 그런 사업에서는 고를 역할이 없다.
 *
 * "고른 적 없음"과는 다르다. 그쪽은 세션에 이 객체 자체가 없는 상태이며,
 * 그때는 기본값을 다시 계산한다.
 */
public record ActiveContext(Long businessId, Long roleAssignmentId) implements Serializable {
}