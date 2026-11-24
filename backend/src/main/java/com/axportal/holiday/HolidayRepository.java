package com.axportal.holiday;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HolidayRepository extends JpaRepository<Holiday, Long> {

    /** 마감 계산이 기간 안의 쉬는 날을 한 번에 읽을 때 쓴다. 출처로 당긴 사유(공휴일/회사 휴무일)를 구분한다. */
    List<Holiday> findByDateBetween(LocalDate from, LocalDate to);

    List<Holiday> findBySourceAndDateBetween(Holiday.Source source, LocalDate from, LocalDate to);

    /** OPS01 관리자 목록. 날짜순으로 보여 준다. */
    List<Holiday> findByDateBetweenOrderByDateAscIdAsc(LocalDate from, LocalDate to);

    /** 내보내기용. 출처별로 날짜순이다. */
    List<Holiday> findBySourceOrderByDateAscIdAsc(Holiday.Source source);
}
