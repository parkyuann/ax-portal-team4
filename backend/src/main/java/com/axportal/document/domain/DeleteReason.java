package com.axportal.document.domain;

/**
 * 문서나 파일을 지우는 이유(명세 DOC07·DOC08).
 *
 * 자유 입력을 받지 않는다. 삭제 사유에 개인정보가 들어가지 않게 하려는 것이다.
 * 감사 로그에도 이 값과 문서 번호만 남기고 제목·파일명·본문은 적지 않는다.
 */
public enum DeleteReason {
    PERSONAL_DATA,
    WRONG_FILE,
    DUPLICATE,
    OTHER
}