package com.axportal.ask;

import com.axportal.ask.dto.AskEvaluationResult;
import com.axportal.ask.dto.AskRequest;
import com.axportal.common.security.AdminGuard;
import com.axportal.common.security.UserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/ask-evaluation")
@RequiredArgsConstructor
public class AskEvaluationController {

    private final AdminGuard adminGuard;
    private final AskService askService;
    private final AskAnswerThreshold answerThreshold;

    @GetMapping("/threshold")
    public AskAnswerThreshold.Setting getThreshold(@AuthenticationPrincipal UserPrincipal principal) {
        adminGuard.require(principal.userId());
        return answerThreshold.current();
    }

    @PutMapping("/threshold")
    public AskAnswerThreshold.Setting saveThreshold(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ThresholdWrite request) {
        adminGuard.require(principal.userId());
        return answerThreshold.save(principal.userId(), request.answerThreshold(), request.version());
    }

    public record ThresholdWrite(
            @NotNull @DecimalMin("0") @DecimalMax("1") @Digits(integer = 1, fraction = 6) BigDecimal answerThreshold,
            @NotNull @PositiveOrZero Integer version) {
    }

    @PostMapping
    public AskEvaluationResult estimate(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody AskRequest request) {
        adminGuard.require(principal.userId());
        return askService.evaluate(principal.userId(), request);
    }
}
