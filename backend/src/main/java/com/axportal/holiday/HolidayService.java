package com.axportal.holiday;

import com.axportal.common.audit.AuditLog;
import com.axportal.common.audit.AuditLogRepository;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.user.UserRoleRepository;
import com.axportal.user.domain.UserRole;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HolidayService {

    private final HolidayApiClient apiClient;
    private final HolidayRepository repository;
    private final UserRoleRepository userRoleRepository;
    private final AuditLogRepository auditLogRepository;

    public HolidayService(HolidayApiClient apiClient, HolidayRepository repository,
                          UserRoleRepository userRoleRepository, AuditLogRepository auditLogRepository) {
        this.apiClient = apiClient;
        this.repository = repository;
        this.userRoleRepository = userRoleRepository;
        this.auditLogRepository = auditLogRepository;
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

    /** OPS01. month가 없으면 한 해 전체. */
    @Transactional(readOnly = true)
    public List<Holiday> list(Long actorId, int year, Integer month) {
        requireAdmin(actorId);
        requireYear(year);
        if (month == null) {
            return repository.findByDateBetweenOrderByDateAscIdAsc(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));
        }
        if (month < 1 || month > 12) {
            throw invalid("month", "1~12 사이여야 합니다.");
        }
        YearMonth ym = YearMonth.of(year, month);
        return repository.findByDateBetweenOrderByDateAscIdAsc(ym.atDay(1), ym.atEndOfMonth());
    }

    /**
     * OPS02. 회사 휴무일 추가.
     * 그 날이 이미 쉬는 날(공휴일이든 회사 휴무일이든)이면 거절해 관리자가 같은 날을 두 번 넣지 않게 한다.
     * 반대로 자동 갱신은 회사 휴무일이 있는 날의 공휴일도 저장한다. 외부 데이터를 버리면 휴무일을 지울 때 공휴일까지 사라진다.
     * 미완료 마감 재계산은 마감 계산(BE06)이 생기면 연결한다(#36).
     */
    @Transactional
    public Holiday addManual(Long actorId, LocalDate date, String name) {
        requireAdmin(actorId);
        requireYear(date.getYear());
        List<Holiday> existing = repository.findByDateBetween(date, date);
        if (!existing.isEmpty()) {
            // 어떤 휴일과 겹치는지 알려 주면 관리자가 바로 이해한다
            String names = String.join(", ", existing.stream().map(Holiday::getName).toList());
            throw new ApiException(ErrorCode.HOLIDAY_ALREADY_EXISTS, List.of(new ApiException.FieldError(
                    "date", "DUPLICATE", "이미 '" + names + "'(으)로 등록된 날짜입니다.")));
        }
        Holiday saved = repository.save(new Holiday(date, name.strip(), Holiday.Source.MANUAL));
        audit("HOLIDAY_CREATE", date.toString(), actorId);
        return saved;
    }

    /** OPS03. 회사 휴무일만 지운다. API로 받은 공휴일은 지워도 다음 갱신 때 다시 들어오므로 거절한다. */
    @Transactional
    public void deleteManual(Long actorId, Long id) {
        requireAdmin(actorId);
        Holiday holiday = repository.findById(id).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        if (holiday.getSource() != Holiday.Source.MANUAL) {
            throw new ApiException(ErrorCode.HOLIDAY_NOT_MANUAL);
        }
        repository.delete(holiday);
        // 행이 사라지면 숫자 id는 의미가 없어 날짜로 남긴다
        audit("HOLIDAY_DELETE", holiday.getDate().toString(), actorId);
    }

    /** OPS04. 관리자가 직접 누르는 갱신. 예약 갱신과 같은 refresh를 쓰고, 외부 실패는 502로 알린다. */
    public RefreshResult refreshByAdmin(Long actorId, int year) {
        requireAdmin(actorId);
        requireYear(year);
        // 키 없이 외부를 호출하면 제공 측 오류 형식에 따라 결과가 달라지므로 먼저 막는다
        if (!apiClient.isConfigured()) {
            throw new ApiException(ErrorCode.HOLIDAY_PROVIDER_NOT_CONFIGURED);
        }
        RefreshResult result;
        try {
            result = refresh(year);
        } catch (HolidayApiClient.HolidayApiException e) {
            throw new ApiException(ErrorCode.HOLIDAY_PROVIDER_UNAVAILABLE);
        }
        audit("HOLIDAY_REFRESH", String.valueOf(year), actorId);
        return result;
    }

    // 권한은 화면이 아니라 서버에서 본다. 공휴일은 모든 과정의 마감에 영향을 주므로 전체 관리자만 바꾼다
    private void requireAdmin(Long actorId) {
        if (userRoleRepository.findByUserId(actorId).stream().noneMatch(UserRole::isGlobalAdmin)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
    }

    // 명세 OPS01의 연도 범위. 특일정보 API가 다루지 않는 해를 막는다
    private static void requireYear(int year) {
        if (year < 2000 || year > 2100) {
            throw invalid("year", "2000~2100 사이여야 합니다.");
        }
    }

    private static ApiException invalid(String field, String message) {
        return new ApiException(ErrorCode.VALIDATION_ERROR,
                List.of(new ApiException.FieldError(field, "INVALID", message)));
    }

    private void audit(String action, String targetId, Long actorId) {
        auditLogRepository.save(AuditLog.of(action, "HOLIDAY", targetId, actorId));
    }

    private static String key(Holiday holiday) {
        return holiday.getDate() + "|" + holiday.getName();
    }
}
