package com.chatz.domain.performance;

import com.chatz.domain.ticket.TicketStatus;

import java.time.Instant;
import java.util.List;

public interface PerformanceRepository {
    List<Session> sessionsStarted(String agentId, Instant from, Instant to);

    List<Session> sessionsOverlapping(String agentId, Instant from, Instant to);

    List<Integer> ratingsReceived(String agentId, Instant from, Instant to);

    TicketCounts ticketCounts(String agentId);

    List<Session> completedSessions(String agentId);

    List<RecentActivity> recent(String agentId, int limit);

    record Session(Instant assignedAt, Instant endedAt) {
    }

    record TicketCounts(long total, long resolved) {
    }

    record RecentActivity(String id, Instant assignedAt, Instant endedAt, String clientName,
                          String clientProfilePictureUrl, String subject, TicketStatus status) {
    }
}
