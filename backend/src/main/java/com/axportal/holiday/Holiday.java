package com.axportal.holiday;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

/**
 * 영업일 판정에 쓰는 쉬는 날.
 * 공휴일(API)과 회사 휴무일(MANUAL)을 한 테이블에 두고 출처로 구분한다.
 * 같은 날에 공휴일이 둘일 수 있어(예: 어린이날과 부처님오신날) 날짜만으로는 유일하지 않다.
 */
@Entity
@Table(name = "holidays")
public class Holiday {

    public enum Source { API, MANUAL }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 마감일처럼 날짜만 필요한 값이라 시각 없이 저장한다. 시각 + UTC 변환으로 하루 밀리는 것을 막는다
    @Column(name = "holiday_date", nullable = false)
    private LocalDate date;

    @Column(nullable = false, length = 200)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Source source;

    protected Holiday() {
    }

    public Holiday(LocalDate date, String name, Source source) {
        this.date = date;
        this.name = name;
        this.source = source;
    }

    /** 이름만 바꾼다. 날짜와 출처는 그대로다. */
    public void rename(String name) {
        this.name = name;
    }

    public Long getId() {
        return id;
    }

    public LocalDate getDate() {
        return date;
    }

    public String getName() {
        return name;
    }

    public Source getSource() {
        return source;
    }
}
