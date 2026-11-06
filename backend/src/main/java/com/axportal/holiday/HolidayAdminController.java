package com.axportal.holiday;

import com.axportal.common.security.UserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** API 명세 13절 OPS01~04. 관리자 권한 검사는 서비스에서 한다. CSRF는 보안 설정이 모든 변경 요청에 건다. */
@RestController
@RequestMapping("/api/admin/holidays")
public class HolidayAdminController {

    private final HolidayService service;

    public HolidayAdminController(HolidayService service) {
        this.service = service;
    }

    /** 명세 15절 Holiday. id는 다른 API처럼 문자열로 내보낸다. */
    public record HolidayResponse(String id, LocalDate date, String name, Holiday.Source source) {
        static HolidayResponse of(Holiday holiday) {
            return new HolidayResponse(String.valueOf(holiday.getId()), holiday.getDate(),
                    holiday.getName(), holiday.getSource());
        }
    }

    public record HolidayItems(List<HolidayResponse> items) {
    }

    public record CreateRequest(@NotNull LocalDate date, @NotBlank @Size(max = 200) String name) {
    }

    public record RefreshRequest(int year) {
    }

    /** OPS01 */
    @GetMapping
    public HolidayItems list(@AuthenticationPrincipal UserPrincipal principal,
                             @RequestParam int year,
                             @RequestParam(required = false) Integer month) {
        return new HolidayItems(service.list(principal.userId(), year, month).stream()
                .map(HolidayResponse::of).toList());
    }

    /** OPS02 */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public HolidayResponse create(@AuthenticationPrincipal UserPrincipal principal,
                                  @Valid @RequestBody CreateRequest request) {
        return HolidayResponse.of(service.addManual(principal.userId(), request.date(), request.name()));
    }

    /** OPS03 */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long id) {
        service.deleteManual(principal.userId(), id);
    }

    /** OPS04. 연도를 빠뜨리면 0이 되어 연도 범위 검사에서 422로 걸린다. */
    @PostMapping("/refresh")
    public HolidayService.RefreshResult refresh(@AuthenticationPrincipal UserPrincipal principal,
                                                @RequestBody RefreshRequest request) {
        return service.refreshByAdmin(principal.userId(), request.year());
    }
}
