package com.chatz.domain.followup;

import com.chatz.domain.ticket.Ticket;

public record FollowUpView(
        FollowUp followUp,
        Ticket ticket,
        String clientName,
        String clientPhone,
        String clientProfilePictureUrl,
        String agentName,
        boolean participant,
        boolean canOpen
) {
}
