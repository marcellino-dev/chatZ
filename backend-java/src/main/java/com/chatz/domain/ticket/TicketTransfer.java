package com.chatz.domain.ticket;

import java.time.Instant;

public record TicketTransfer(
        String id,
        String reason,
        String ticketId,
        String fromUserId,
        String toUserId,
        String toSectorId,
        Instant createdAt,
        UserSummary fromUser,
        UserSummary toUser,
        SectorSummary toSector
) {
    public record UserSummary(String id, String name, String role) {
    }

    public record SectorSummary(String id, String name, String slug) {
    }
}
