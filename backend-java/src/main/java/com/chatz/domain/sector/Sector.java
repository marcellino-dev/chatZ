package com.chatz.domain.sector;

import java.time.Instant;

public record Sector(
        String id,
        String name,
        String slug,
        String description,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
}
