package com.chatz.domain.ticket;

import java.time.Instant;

public record Ticket(
        String id,
        String subject,
        TicketStatus status,
        TicketPriority priority,
        TicketChannel channel,
        String sectorId,
        String clientId,
        String requestedAgentId,
        boolean requestedAnyAgent,
        String agentId,
        Instant createdAt,
        Instant updatedAt,
        Instant closedAt
) {
}
