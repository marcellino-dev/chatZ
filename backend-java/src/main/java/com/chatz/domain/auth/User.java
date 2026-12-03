package com.chatz.domain.auth;

import java.time.Instant;

public record User(
        String id,
        String name,
        Role role,
        boolean active,
        String email,
        String passwordHash,
        String phone,
        String company,
        String profilePictureUrl,
        AgentStatus status,
        Instant statusChangedAt,
        boolean soundEnabled,
        boolean desktopNotifications,
        String notificationSound,
        String sectorId,
        SectorSummary sector,
        Instant createdAt
) {
}
