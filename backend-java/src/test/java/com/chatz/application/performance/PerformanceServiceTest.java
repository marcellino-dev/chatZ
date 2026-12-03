package com.chatz.application.performance;

import com.chatz.application.ApplicationException;
import com.chatz.domain.performance.PerformanceRepository;
import com.chatz.domain.performance.PerformanceRepository.RecentActivity;
import com.chatz.domain.performance.PerformanceRepository.Session;
import com.chatz.domain.performance.PerformanceRepository.TicketCounts;
import com.chatz.domain.ticket.TicketStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PerformanceServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-03T12:00:00Z");
    @Mock
    private PerformanceRepository performance;

    @Test
    void metricsAggregateSessionsAndRatingDistribution() {
        Instant from = NOW.minusSeconds(5000);
        Instant to = NOW.plusSeconds(1000);
        when(performance.sessionsStarted("agent-1", from, to)).thenReturn(List.of(
                new Session(NOW.minusSeconds(1), NOW),
                new Session(NOW.minusSeconds(2), null)));
        when(performance.ratingsReceived("agent-1", from, to)).thenReturn(List.of(4, 5));

        PerformanceService.Metrics result = service().metrics("agent-1", from, to);

        assertEquals(2, result.assignmentsStarted());
        assertEquals(1, result.assignmentsCompleted());
        assertEquals(1, result.activeAssignments());
        assertEquals(3000, result.totalAssignmentDurationMs());
        assertEquals(4.5, result.averageRating());
        assertEquals(1, result.ratingDistribution().get(4));
        assertEquals(1, result.ratingDistribution().get(5));
    }

    @Test
    void dailyReturnsOneZeroFilledPointForRequestedLocalDay() {
        Instant from = Instant.parse("2026-12-03T03:00:00Z");
        Instant to = Instant.parse("2026-12-04T03:00:00Z");
        when(performance.sessionsOverlapping("agent-1", from, to)).thenReturn(List.of());

        List<PerformanceService.DailyPoint> result = service().daily(
                "agent-1", from, to, java.time.ZoneId.of("America/Sao_Paulo"));

        assertEquals(1, result.size());
        assertEquals("2026-12-03", result.get(0).date());
        assertEquals(0, result.get(0).assignmentsStarted());
    }

    @Test
    void performancePeriodCannotExceedThirtyTwoDays() {
        ApplicationException error = assertThrows(ApplicationException.class,
                () -> service().metrics("agent-1", NOW.minusSeconds(33L * 24 * 60 * 60), NOW));

        assertEquals(400, error.status());
        verify(performance, never()).sessionsStarted("agent-1",
                NOW.minusSeconds(33L * 24 * 60 * 60), NOW);
    }

    @Test
    void recentActivityReportsElapsedAssignmentDuration() {
        when(performance.recent("agent-1", 1)).thenReturn(List.of(new RecentActivity(
                "session-1", NOW.minusSeconds(5), null, "Cliente", null, "Ajuda", TicketStatus.IN_PROGRESS)));

        PerformanceService.RecentActivityResponse result = service().recent("agent-1", 1).get(0);

        assertEquals(NOW.minusSeconds(5), result.createdAt());
        assertEquals(5000, result.durationMs());
    }

    private PerformanceService service() {
        return new PerformanceService(performance, Clock.fixed(NOW, ZoneOffset.UTC));
    }
}
