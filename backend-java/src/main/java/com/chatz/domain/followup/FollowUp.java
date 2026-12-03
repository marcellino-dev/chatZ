package com.chatz.domain.followup;

import java.time.Instant;

public record FollowUp(
        String id,
        String ticketId,
        String creatorId,
        Instant scheduledAt,
        String note,
        Instant createdAt,
        Instant updatedAt,
        Instant completedAt,
        Instant cancelledAt
) {
}
