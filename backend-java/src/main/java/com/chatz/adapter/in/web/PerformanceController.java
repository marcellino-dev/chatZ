package com.chatz.adapter.in.web;

import com.chatz.adapter.in.security.UserPrincipal;
import com.chatz.application.ApplicationException;
import com.chatz.application.performance.PerformanceService;
import com.chatz.application.performance.PerformanceService.DailyPoint;
import com.chatz.application.performance.PerformanceService.Metrics;
import com.chatz.application.performance.PerformanceService.RecentActivityResponse;
import com.chatz.application.performance.PerformanceService.Summary;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.List;

@RestController
@RequestMapping("/performance")
public class PerformanceController {
    private final PerformanceService performance;

    public PerformanceController(PerformanceService performance) {
        this.performance = performance;
    }

    @GetMapping("/mine")
    public Metrics mine(@AuthenticationPrincipal UserPrincipal principal,
                        @RequestParam String from, @RequestParam String to) {
        return performance.metrics(principal.id(), parseInstant(from), parseInstant(to));
    }

    @GetMapping("/mine/summary")
    public Summary summary(@AuthenticationPrincipal UserPrincipal principal) {
        return performance.summary(principal.id());
    }

    @GetMapping("/mine/daily")
    public List<DailyPoint> daily(@AuthenticationPrincipal UserPrincipal principal,
                                  @RequestParam String from, @RequestParam String to,
                                  @RequestParam(defaultValue = "UTC") String timeZone) {
        try {
            return performance.daily(principal.id(), parseInstant(from), parseInstant(to), ZoneId.of(timeZone));
        } catch (java.time.DateTimeException exception) {
            throw new ApplicationException("Fuso horário inválido", 400);
        }
    }

    @GetMapping("/mine/recent")
    public List<RecentActivityResponse> recent(@AuthenticationPrincipal UserPrincipal principal,
                                               @RequestParam(defaultValue = "5") int limit) {
        return performance.recent(principal.id(), limit);
    }

    private static Instant parseInstant(String value) {
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException ignored) {
            try {
                return LocalDateTime.parse(value).atZone(ZoneId.systemDefault()).toInstant();
            } catch (DateTimeParseException ignoredLocalDateTime) {
                try {
                    return LocalDate.parse(value).atStartOfDay(ZoneOffset.UTC).toInstant();
                } catch (DateTimeParseException exception) {
                    throw new ApplicationException("Período inválido", 400);
                }
            }
        }
    }
}
