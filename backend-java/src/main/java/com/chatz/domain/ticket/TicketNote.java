package com.chatz.domain.ticket;

import java.time.Instant;

public record TicketNote(
        String id,
        String content,
        String ticketId,
        String authorId,
        Instant createdAt,
        Instant updatedAt,
        Author author
) {
    public record Author(String id, String name, String role) {
    }
}
