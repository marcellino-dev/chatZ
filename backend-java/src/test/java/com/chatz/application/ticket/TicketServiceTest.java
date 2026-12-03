package com.chatz.application.ticket;

import com.chatz.application.ApplicationException;
import com.chatz.application.performance.TicketRatingService;
import com.chatz.application.realtime.RealtimeEventPort;
import com.chatz.domain.auth.Role;
import com.chatz.domain.ticket.Ticket;
import com.chatz.domain.ticket.TicketChannel;
import com.chatz.domain.ticket.TicketPriority;
import com.chatz.domain.ticket.TicketRepository;
import com.chatz.domain.ticket.TicketStatus;
import com.chatz.domain.ticket.TicketView;
import com.chatz.domain.ticket.TicketHistoryView;
import com.chatz.domain.ticket.TicketRepository.TicketHistoryFilter;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.eq;

@ExtendWith(MockitoExtension.class)
class TicketServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-03T12:00:00Z");

    @Mock
    private TicketRepository tickets;
    @Mock
    private TicketRatingService ticketRatings;
    @Mock
    private RealtimeEventPort realtime;

    @Test
    void agentClaimUsesAtomicClaimAndReturnsConflictIfTicketWasTaken() {
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket(TicketStatus.WAITING, null)));
        when(tickets.claimForAgent("ticket-1", "agent-1", "sector-1", null)).thenReturn(0);

        ApplicationException error = assertThrows(ApplicationException.class,
                () -> service().assign("agent-1", Role.AGENT, "sector-1", "ticket-1"));

        assertEquals(409, error.status());
        verify(tickets, never()).assignByAdmin("ticket-1", "agent-1");
    }

    @Test
    void agentCannotClaimTicketOutsideTheirSector() {
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket(TicketStatus.WAITING, null)));

        ApplicationException error = assertThrows(ApplicationException.class,
                () -> service().assign("agent-1", Role.AGENT, "sector-2", "ticket-1"));

        assertEquals(403, error.status());
        verify(tickets, never()).claimForAgent("ticket-1", "agent-1", "sector-2", null);
    }

    @Test
    void closingTicketRecordsClosedTimeAndReturnsUpdatedView() {
        Ticket updated = ticket(TicketStatus.CLOSED, "agent-1");
        TicketView view = view(updated);
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket(TicketStatus.IN_PROGRESS, "agent-1")));
        when(tickets.isParticipant("ticket-1", "agent-1")).thenReturn(false);
        when(tickets.findView("ticket-1", false, false)).thenReturn(Optional.of(view));

        TicketView result = service().updateStatus("agent-1", Role.AGENT, "sector-1", "ticket-1", "CLOSED");

        assertEquals(TicketStatus.CLOSED, result.ticket().status());
        verify(tickets).updateStatus("ticket-1", TicketStatus.CLOSED, NOW);
        verify(ticketRatings).request("ticket-1", NOW);
    }

    @Test
    void invalidStatusIsRejected() {
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket(TicketStatus.IN_PROGRESS, "agent-1")));
        when(tickets.isParticipant("ticket-1", "agent-1")).thenReturn(false);

        ApplicationException error = assertThrows(ApplicationException.class,
                () -> service().updateStatus("agent-1", Role.AGENT, "sector-1", "ticket-1", "UNKNOWN"));

        assertEquals(400, error.status());
        verify(tickets, never()).updateStatus(org.mockito.ArgumentMatchers.eq("ticket-1"),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void agentHistoryIsLimitedToTheirTicketsAndTrimsSearchQuery() {
        when(tickets.findHistoryViews(new TicketHistoryFilter("agent-1", Role.AGENT, null, "cliente")))
                .thenReturn(List.of(new TicketHistoryView(view(ticket(TicketStatus.CLOSED, "agent-1")), "resposta")));

        List<TicketHistoryView> result = service().listHistory("agent-1", Role.AGENT, " cliente ", "other-agent");

        assertEquals(1, result.size());
        verify(tickets).findHistoryViews(eq(new TicketHistoryFilter("agent-1", Role.AGENT, null, "cliente")));
    }

    @Test
    void clientsCannotReadTicketHistory() {
        ApplicationException error = assertThrows(ApplicationException.class,
                () -> service().listHistory("client-1", Role.CLIENT, null, null));

        assertEquals(403, error.status());
        verify(tickets, never()).findHistoryViews(org.mockito.ArgumentMatchers.any());
    }

    private TicketService service() {
        return new TicketService(tickets, ticketRatings, realtime, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private Ticket ticket(TicketStatus status, String agentId) {
        return new Ticket("ticket-1", "Ajuda", status, TicketPriority.MEDIUM, TicketChannel.WEB,
                "sector-1", "client-1", null, false, agentId, NOW, NOW, null);
    }

    private TicketView view(Ticket ticket) {
        return new TicketView(ticket, null, null, null, null, List.of(), null, null);
    }
}
