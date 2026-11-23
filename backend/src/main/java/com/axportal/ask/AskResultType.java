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

    /** DB 값을 API 값으로 바꾼다. 관리자 목록 응답이 쓴다. */
    public static AskResultType fromDb(String dbValue) {
        for (AskResultType type : values()) {
            if (type.dbValue.equals(dbValue)) {
                return type;
            }
        }
        throw new IllegalArgumentException("알 수 없는 결과 유형입니다: " + dbValue);
    }
}