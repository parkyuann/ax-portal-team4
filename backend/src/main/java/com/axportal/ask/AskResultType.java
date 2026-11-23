package com.axportal.ask;

/**
 * 물어보기 결과 유형. API 값과 DB 값이 다르다(명세 15절 QuestionLog).
 *
 * 로그는 DB 값으로 저장하고 응답은 API 값(이름 그대로)으로 나간다. 변환 규칙이 흩어지지
 * 않도록 여기 한 곳에 둔다.
 */
public enum AskResultType {

    ANSWER("QA_ANSWER"),
    CANDIDATES("CANDIDATES"),
    DOCUMENTS("DOCUMENT_EXCERPT"),
    SCREEN("SCREEN_LINK"),
    NO_ANSWER("NO_EVIDENCE");

    private final String dbValue;

    AskResultType(String dbValue) {
        this.dbValue = dbValue;
    }

    public String dbValue() {
        return dbValue;
    }
}