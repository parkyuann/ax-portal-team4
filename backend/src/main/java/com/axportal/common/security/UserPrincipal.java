package com.axportal.common.security;

/**
 * 세션에 들어가는 로그인 사용자 식별자.
 * 역할과 상태는 요청마다 DB에서 다시 읽는다.
 * 세션에 복사해두면 관리자가 역할을 바꿔도 로그아웃 전까지 반영되지 않기 때문이다.
 */
public record UserPrincipal(Long userId, String email) {
}