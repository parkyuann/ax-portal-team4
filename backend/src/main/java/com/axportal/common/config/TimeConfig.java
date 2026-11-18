package com.axportal.common.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 서비스가 쓰는 시계. 시간대를 KST로 고정한다.
 *
 * LocalDate.now()는 JVM 기본 시간대를 따른다. 컨테이너가 UTC로 뜨면 KST 00:00~09:00에
 * "오늘"이 하루 어긋나 마감 상태와 과정 진행 상태가 틀리게 나온다. 날짜로 판정하는 곳은
 * 이 시계를 주입받아 LocalDate.now(clock)으로 쓴다. 테스트는 이 빈을 고정 시계로 바꿔
 * 경계 시각을 재현한다.
 *
 * 시간대는 설정값이 아니라 상수다. 값이 틀리면 날짜 판정이 조용히 어긋나는데, 이
 * 서비스는 한국 시간 외에 쓰는 곳이 없다. HolidayScheduler도 KST로 고정돼 있다.
 */
@Configuration
public class TimeConfig {

    public static final ZoneId KST = ZoneId.of("Asia/Seoul");

    @Bean
    public Clock clock() {
        return Clock.system(KST);
    }
}