package com.axportal.holiday;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class HolidayService {

    private final HolidayApiClient apiClient;
    private final HolidayRepository repository;

    public HolidayService(HolidayApiClient apiClient, HolidayRepository repository) {
        this.apiClient = apiClient;
        this.repository = repository;
    }

    /** OPS04 응답 모양. 같은 날짜의 이름 변경은 드물어 updated는 아직 세지 않는다. */
    public record RefreshResult(int added, int updated, int unchanged) {
    }

    /**
     * 한 해의 공휴일을 외부 API에서 받아 없는 것만 추가한다.
     * 몇 번을 돌려도 결과가 같으므로, 서비스 시작 때 다시 돌리는 것만으로 놓친 예약 실행이 메워진다.
     * 외부 호출이 실패하면 아무것도 바꾸지 않는다(기존 공휴일을 지우지 않는다).
     */
    public RefreshResult refresh(int year) {
        // 외부 호출 동안 DB 연결을 붙잡지 않도록 트랜잭션 밖에서 먼저 받아 온다
        List<Holiday> fetched = apiClient.fetch(year);

        Set<String> known = new HashSet<>();
        for (Holiday holiday : repository.findBySourceAndDateBetween(
                Holiday.Source.API, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31))) {
            known.add(key(holiday));
        }

        // known에 넣으면서 거르므로 API 응답 안의 중복도 함께 걸러진다
        List<Holiday> toAdd = fetched.stream().filter(holiday -> known.add(key(holiday))).toList();
        // 한계: 수동 갱신과 예약 갱신이 같은 순간에 겹치면 유니크 제약 위반으로 한쪽이 실패한다. 다음 실행에서 메워진다
        repository.saveAll(toAdd);

        return new RefreshResult(toAdd.size(), 0, fetched.size() - toAdd.size());
    }

    private static String key(Holiday holiday) {
        return holiday.getDate() + "|" + holiday.getName();
    }
}
