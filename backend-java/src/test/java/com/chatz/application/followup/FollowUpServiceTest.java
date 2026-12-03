package com.chatz.application.followup;

import com.chatz.application.ApplicationException;
import com.chatz.application.ticket.TicketService;
import com.chatz.domain.auth.Role;
import com.chatz.domain.followup.FollowUp;
import com.chatz.domain.followup.FollowUpRepository;
import com.chatz.domain.followup.FollowUpView;
import com.chatz.domain.ticket.Ticket;
import com.chatz.domain.ticket.TicketChannel;
import com.chatz.domain.ticket.TicketPriority;
import com.chatz.domain.ticket.TicketStatus;
import com.chatz.domain.ticket.TicketView;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FollowUpServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-03T12:00:00Z");

    @Mock
    private FollowUpRepository followUps;
    @Mock
    private TicketService tickets;

    @Test
    void createRejectsDateThatIsNotInTheFuture() {
        ApplicationException error = assertThrows(ApplicationException.class,
                () -> service().create("agent-1", "sector-1", Role.AGENT,
                        "ticket-1", NOW, null));

        assertEquals(400, error.status());
        verify(tickets, never()).get("agent-1", Role.AGENT, "sector-1", "ticket-1");
    }

    @Test
    void createChecksTicketAccessAndReturnsOpenPermission() {
        Instant scheduledAt = NOW.plusSeconds(3600);
        FollowUp followUp = followUp(scheduledAt);
        FollowUpView view = view(followUp, ticket("agent-1"));
        when(tickets.get("agent-1", Role.AGENT, "sector-1", "ticket-1"))
                .thenReturn(new TicketView(ticket("agent-1"), null, null, null, null, List.of(), List.of(), null));
        when(followUps.create("ticket-1", "agent-1", scheduledAt, "ligar"))
                .thenReturn(followUp);
        when(followUps.findView("followup-1", "agent-1")).thenReturn(Optional.of(view));

        FollowUpView result = service().create("agent-1", "sector-1", Role.AGENT,
                "ticket-1", scheduledAt, " ligar ");

        assertEquals("ligar", result.followUp().note());
        assertTrue(result.canOpen());
    }

    @Test
    void onlyCreatorCanCompleteFollowUp() {
        when(followUps.findById("followup-1"))
                .thenReturn(Optional.of(followUp(NOW.plusSeconds(3600), "agent-2")));

        ApplicationException error = assertThrows(ApplicationException.class,
                () -> service().complete("agent-1", "sector-1", Role.AGENT, "followup-1"));

        assertEquals(403, error.status());
        verify(followUps, never()).complete("followup-1", "agent-1", NOW);
    }

    private FollowUpService service() {
        return new FollowUpService(followUps, tickets, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private FollowUp followUp(Instant scheduledAt) {
        return followUp(scheduledAt, "agent-1");
    }

    private FollowUp followUp(Instant scheduledAt, String creatorId) {
        return new FollowUp("followup-1", "ticket-1", creatorId, scheduledAt, "ligar",
                NOW, NOW, null, null);
    }

    private Ticket ticket(String agentId) {
        return new Ticket("ticket-1", "Ajuda", TicketStatus.IN_PROGRESS, TicketPriority.MEDIUM,
                TicketChannel.WHATSAPP, "sector-1", "client-1", null, false,
                agentId, NOW, NOW, null);
    }

    private FollowUpView view(FollowUp followUp, Ticket ticket) {
        return new FollowUpView(followUp, ticket, "Cliente", "+5511999999999", null,
                "Atendente", false, false);
    }
}
