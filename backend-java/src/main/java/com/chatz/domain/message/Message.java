package com.chatz.domain.message;

import java.time.Instant;

public record Message(
        String id,
        String content,
        boolean read,
        MessageAttachment attachment,
        String ticketId,
        String senderId,
        Instant createdAt,
        Sender sender
) {
    public record Sender(
            String id,
            String name,
            String company,
            String role,
            String profilePictureUrl
    ) {
    }
}
