package com.chatz.domain.quickreply;

import java.time.Instant;

public record QuickReply(
        String id,
        String title,
        String content,
        String category,
        Instant createdAt,
        Instant updatedAt
) {
}
