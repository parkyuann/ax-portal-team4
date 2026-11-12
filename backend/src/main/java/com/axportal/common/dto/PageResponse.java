package com.axportal.common.dto;

import java.util.List;
import org.springframework.data.domain.Page;

/**
 * 명세 1.3 목록 응답.
 * Spring의 Page 직렬화와 모양이 달라 공통 record로 감싼다.
 * page는 1부터 센다. Spring Pageable은 0부터이므로 변환해서 담는다.
 */
public record PageResponse<T>(
        List<T> items,
        int page,
        int size,
        long totalElements,
        int totalPages) {

    /** 조회 결과의 페이지 정보는 그대로 쓰고 items만 응답 모양으로 바꾼 것을 받는다. */
    public static <T> PageResponse<T> of(Page<?> found, List<T> items) {
        return new PageResponse<>(
                items,
                found.getNumber() + 1,
                found.getSize(),
                found.getTotalElements(),
                found.getTotalPages());
    }
}