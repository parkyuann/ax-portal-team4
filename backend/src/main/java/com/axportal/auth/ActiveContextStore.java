package com.axportal.auth;

import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;

/**
 * 활성 컨텍스트를 세션에 넣고 꺼낸다(명세 AUTH07 "컨텍스트는 세션에 저장").
 *
 * 세션을 아는 코드를 여기 한 곳에 가둔다. 서비스가 HttpSession을 받으면
 * 웹을 알게 되어 테스트가 무거워지고, 조립기는 로그인·내 정보·컨텍스트 전환이
 * 함께 쓰는 자리라 세션을 몰라야 한다.
 */
@Component
public class ActiveContextStore {

    private static final String KEY = "activeContext";

    /** 고른 적이 없으면 null. 그때는 기본값을 다시 계산한다. */
    public ActiveContext load(HttpSession session) {
        if (session == null) {
            return null;
        }
        return session.getAttribute(KEY) instanceof ActiveContext context ? context : null;
    }

    public void save(HttpSession session, ActiveContext context) {
        session.setAttribute(KEY, context);
    }
}