package com.chatz.application.performance;

import com.chatz.application.ApplicationException;
import com.chatz.domain.performance.PerformanceRepository;
import com.chatz.domain.performance.PerformanceRepository.RecentActivity;
import com.chatz.domain.performance.PerformanceRepository.Session;
import com.chatz.domain.performance.PerformanceRepository.TicketCounts;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class PerformanceService {
    private static final long MAX_PERIOD_MS = 32L * 24 * 60 * 60 * 1000;
    private final PerformanceRepository performance;
    private final Clock clock;

    public PerformanceService(PerformanceRepository performance, Clock clock) {
        this.performance = performance;
        this.clock = clock;
    }

    public Metrics metrics(String agentId, Instant from, Instant to) {
        validatePeriod(from, to);
        Instant now = Instant.now(clock);
        List<Session> sessions = performance.sessionsStarted(agentId, from, to);
        List<Integer> ratings = performance.ratingsReceived(agentId, from, to);
        List<Long> durations = sessions.stream()
                .map(session -> Math.max(0, duration(session.assignedAt(), session.endedAt(), now)))
                .toList();
        long totalDuration = durations.stream().mapToLong(Long::longValue).sum();
        Map<Integer, Long> distribution = new LinkedHashMap<>();
        for (int score = 1; score <= 5; score++) {
            distribution.put(score, 0L);
        }
        for (Integer score : ratings) {
            if (score != null && score >= 1 && score <= 5) {
                distribution.compute(score, (ignored, count) -> count + 1);
            }
        }
        double averageRating = ratings.isEmpty() ? Double.NaN
                : Math.round(ratings.stream().mapToInt(Integer::intValue).average().orElse(0) * 10) / 10.0;
        return new Metrics(sessions.size(),
                sessions.stream().filter(session -> session.endedAt() != null).count(),
                sessions.stream().filter(session -> session.endedAt() == null).count(),
                totalDuration, durations.isEmpty() ? null : Math.round((double) totalDuration / durations.size()),
                ratings.size(), Double.isNaN(averageRating) ? null : averageRating, distribution);
    }

    public Summary summary(String agentId) {
        TicketCounts counts = performance.ticketCounts(agentId);
        List<Session> completed = performance.completedSessions(agentId);
        List<Long> durations = completed.stream()
                .map(session -> Math.max(0, duration(session.assignedAt(), session.endedAt(), Instant.EPOCH)))
                .toList();
        Long average = durations.isEmpty() ? null
                : Math.round((double) durations.stream().mapToLong(Long::longValue).sum() / durations.size());
        return new Summary(counts.total(), counts.resolved(), average);
    }

    public List<DailyPoint> daily(String agentId, Instant from, Instant to, ZoneId zone) {
        validatePeriod(from, to);
        List<Session> sessions = performance.sessionsOverlapping(agentId, from, to);
        LocalDate first = from.atZone(zone).toLocalDate();
        LocalDate last = to.minusNanos(1).atZone(zone).toLocalDate();
        List<DailyPoint> result = new ArrayList<>();
        for (LocalDate day = first; !day.isAfter(last); day = day.plusDays(1)) {
            Instant dayEnd = day.plusDays(1).atStartOfDay(zone).toInstant();
            if (dayEnd.isAfter(to)) {
                dayEnd = to;
            }
            long started = 0;
            long completed = 0;
            long active = 0;
            for (Session session : sessions) {
                if (!session.assignedAt().isBefore(from) && session.assignedAt().isBefore(to)
                        && session.assignedAt().atZone(zone).toLocalDate().equals(day)) {
                    started++;
                }
                if (session.endedAt() != null && !session.endedAt().isBefore(from)
                        && session.endedAt().isBefore(to)
                        && session.endedAt().atZone(zone).toLocalDate().equals(day)) {
                    completed++;
                }
                if (session.assignedAt().isBefore(dayEnd)
                        && (session.endedAt() == null || !session.endedAt().isBefore(dayEnd))) {
                    active++;
                }
            }
            result.add(new DailyPoint(day.toString(), started, completed, active));
        }
        return result;
    }

    public List<RecentActivityResponse> recent(String agentId, int limit) {
        if (limit < 1 || limit > 50) {
            throw new ApplicationException("Dados inválidos", 400);
        }
        Instant now = Instant.now(clock);
        return performance.recent(agentId, limit).stream()
                .map(activity -> new RecentActivityResponse(activity.id(), activity.assignedAt(),
                        activity.clientName(), activity.clientProfilePictureUrl(), activity.subject(),
                        Math.max(0, duration(activity.assignedAt(), activity.endedAt(), now)), activity.status()))
                .toList();
    }

    private void validatePeriod(Instant from, Instant to) {
        if (from == null || to == null || !from.isBefore(to)
                || to.toEpochMilli() - from.toEpochMilli() > MAX_PERIOD_MS) {
            throw new ApplicationException("Período inválido", 400);
        }
    }

    private long duration(Instant assignedAt, Instant endedAt, Instant now) {
        return (endedAt == null ? now : endedAt).toEpochMilli() - assignedAt.toEpochMilli();
    }

    public record Metrics(long assignmentsStarted, long assignmentsCompleted, long activeAssignments,
                          long totalAssignmentDurationMs, Long averageAssignmentDurationMs,
                          long ratingsReceived, Double averageRating, Map<Integer, Long> ratingDistribution) {
    }

    public record Summary(long totalConversations, long resolved, Long averageAssignmentDurationMs) {
    }

    public record DailyPoint(String date, long assignmentsStarted, long assignmentsCompleted,
                             long activeAssignments) {
    }

    public record RecentActivityResponse(String id, Instant createdAt, String clientName,
                                         String clientProfilePictureUrl, String subject,
                                         long durationMs, com.chatz.domain.ticket.TicketStatus status) {
    }
}
