package com.axportal.task;

import java.time.LocalDate;

/**
 * 마감 상태를 가를 경계 날짜.
 *
 * 요청마다 한번 계산해서 그 요청 안에서 같이 쓴다
 * 처리도중 자정이 지나도 한 응답 안의 판정이 어긋나지 않게 하려고 하는 것이다.
 *
 * @param today        오늘
 * @param dueSoonUntil 마감 임박의 끝. 오늘부터 영업일로 센다
 * @param within7Days  7일 이내의 끝
 */
public record DeadlineBounds(LocalDate today, LocalDate dueSoonUntil, LocalDate within7Days) {
}