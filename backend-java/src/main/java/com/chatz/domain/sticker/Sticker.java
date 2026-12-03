package com.chatz.domain.sticker;

import java.time.Instant;

public record Sticker(
        String id,
        String name,
        String url,
        String filename,
        String mimetype,
        int size,
        String userId,
        String sourceMessageId,
        Instant createdAt
) {
}
