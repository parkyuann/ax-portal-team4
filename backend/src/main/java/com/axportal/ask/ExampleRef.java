package com.axportal.ask;

/**
 * NLP에 함께 보내는 의도 예시 한 건. 현재 DB에서 읽은 활성 예시다.
 * 검색 요청에는 intentId와 question만 싣고, id는 예시 준비 호출이 쓴다.
 *
 * NLP는 이 목록으로 의도 점수를 계산한다. 포털 DB의 intentId를 그대로 쓰므로
 * NLP가 돌려주는 의도 번호도 같은 번호다.
 */
public record ExampleRef(Long id, Long intentId, String question) {
}
