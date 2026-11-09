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
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class HolidayService {

    private static final Logger log = LoggerFactory.getLogger(HolidayService.class);

    private final HolidayApiClient apiClient;
    private final HolidayRepository repository;
    private final UserRoleRepository userRoleRepository;
    private final AuditLogRepository auditLogRepository;
    private final TransactionTemplate transaction;

    public HolidayService(HolidayApiClient apiClient, HolidayRepository repository,
                          UserRoleRepository userRoleRepository, AuditLogRepository auditLogRepository,
                          PlatformTransactionManager transactionManager) {
        this.apiClient = apiClient;
        this.repository = repository;
        this.userRoleRepository = userRoleRepository;
        this.auditLogRepository = auditLogRepository;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * OPS04 응답 모양. 날짜나 이름이 바뀐 공휴일은 removed 1 + added 1로 센다.
     * 그래서 updated는 항상 0이다(명세 응답 모양을 유지하려고 남겨 둔다).
     * removalSkipped는 대량 삭제 방지가 작동해 삭제를 건너뛰었는지다. 관리자 화면이 "삭제하지 않았다"고 안내할 수 있게 한다.
     */
    public record RefreshResult(int added, int updated, int unchanged, int removed, boolean removalSkipped) {
    }

    /**
     * 한 해의 API 공휴일을 제공 측 응답과 맞춘다. 응답에 새로 생긴 것은 추가하고, 응답에서 빠진 것(취소·날짜 변경)은 지운다.
     * 회사 휴무일(MANUAL)은 건드리지 않는다.
     * 몇 번을 돌려도 결과가 같으므로, 서비스 시작 때 다시 돌리는 것만으로 놓친 예약 실행이 메워진다.
     * 외부 호출이 실패하면 아무것도 바꾸지 않는다.
     */
    public RefreshResult refresh(int year) {
        // 외부 호출 동안 DB 연결을 붙잡지 않도록 트랜잭션 밖에서 먼저 받아 온다
        List<Holiday> fetched = apiClient.fetch(year);
        // 삭제와 추가가 반쯤만 반영되지 않게 DB 변경만 한 트랜잭션으로 묶는다.
        // 같은 클래스의 refreshByAdmin에서도 부르므로 @Transactional(프록시) 대신 TransactionTemplate을 쓴다
        return transaction.execute(status -> sync(year, fetched));
    }

    private RefreshResult sync(int year, List<Holiday> fetched) {
        List<Holiday> existing = repository.findBySourceAndDateBetween(
                Holiday.Source.API, LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));

        // 키 집합에 넣으면서 거르므로 API 응답 안의 중복도 함께 걸러진다
        Set<String> fetchedKeys = new HashSet<>();
        List<Holiday> received = fetched.stream().filter(holiday -> fetchedKeys.add(key(holiday))).toList();
        Set<String> existingKeys = existing.stream().map(HolidayService::key).collect(Collectors.toSet());

        List<Holiday> toAdd = received.stream().filter(holiday -> !existingKeys.contains(key(holiday))).toList();
        List<Holiday> toRemove = existing.stream().filter(holiday -> !fetchedKeys.contains(key(holiday))).toList();

        // 제공 측이 빈 응답이나 일부만 주는 장애를 취소로 오해해 한 해 공휴일을 지우지 않게 한다.
        // 정상적인 취소는 한 해에 한두 건이라 응답이 기존의 절반 미만이면 장애로 보고 삭제만 건너뛴다(추가는 한다)
        boolean removalSkipped = !toRemove.isEmpty() && received.size() * 2 < existing.size();
        if (removalSkipped) {
            log.warn("공휴일 응답이 기존보다 크게 적어 삭제를 건너뜁니다 year={} existing={} received={}",
                    year, existing.size(), received.size());
            toRemove = List.of();
        }

        repository.deleteAll(toRemove);
        for (Holiday holiday : toRemove) {
            // 감사 로그에는 날짜만 남으므로 이름은 애플리케이션 로그로 남긴다
            log.info("제공 측에서 빠진 공휴일을 지웁니다 date={} name={}", holiday.getDate(), holiday.getName());
            audit("HOLIDAY_API_REMOVE", holiday.getDate().toString(), null);
        }
        // 한계: 수동 갱신과 예약 갱신이 같은 순간에 겹치면 유니크 제약 위반으로 한쪽이 실패한다. 다음 실행에서 메워진다
        repository.saveAll(toAdd);
        // 쉬는 날이 바뀌면 미완료 마감 재계산이 필요하다(질의응답 25번). 마감 계산(BE06)이 생기면 여기서 연결한다(#36)

        return new RefreshResult(toAdd.size(), 0, received.size() - toAdd.size(), toRemove.size(), removalSkipped);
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
