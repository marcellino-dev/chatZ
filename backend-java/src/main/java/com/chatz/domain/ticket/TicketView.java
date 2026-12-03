package com.chatz.domain.ticket;

import java.time.Instant;
import java.util.List;

public record TicketView(
        Ticket ticket,
        SectorRef sector,
        UserRef client,
        UserRef agent,
        UserRef requestedAgent,
        List<Participant> participants,
        List<TagRef> tags,
        Long messageCount
) {
    public record SectorRef(String id, String name, String slug) {
    }

    public record UserRef(
            String id,
            String name,
            String email,
            String company,
            String phone,
            String role,
            String profilePictureUrl
    ) {
    }

    public record Participant(
            String id,
            String ticketId,
            String userId,
            String addedById,
            Instant createdAt,
            UserRef user,
            UserRef addedBy
    ) {
    }

    public record TagRef(String id, String name) {
    }
}
