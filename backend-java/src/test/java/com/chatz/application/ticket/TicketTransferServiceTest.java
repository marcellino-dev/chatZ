package com.chatz.application.ticket;

import com.chatz.application.ApplicationException;
import com.chatz.application.realtime.RealtimeEventPort;
import com.chatz.domain.auth.Role;
import com.chatz.domain.ticket.Ticket;
import com.chatz.domain.ticket.TicketChannel;
import com.chatz.domain.ticket.TicketPriority;
import com.chatz.domain.ticket.TicketRepository;
import com.chatz.domain.ticket.TicketStatus;
import com.chatz.domain.ticket.TicketTransfer;
import com.chatz.domain.ticket.TicketTransferRepository;
import com.chatz.domain.ticket.TicketView;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TicketTransferServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-03T12:00:00Z");

    @Mock
    private TicketTransferRepository transfers;
    @Mock
    private TicketService ticketService;
    @Mock
    private TicketRepository tickets;
    @Mock
    private RealtimeEventPort realtime;

    @Test
    void transferRequiresExactlyOneDestination() {
        ApplicationException error = assertThrows(ApplicationException.class,
                () -> service().transfer("agent-1", Role.AGENT, "sector-1",
                        "ticket-1", null, null, null));

        assertEquals(400, error.status());
        verify(tickets, never()).findById("ticket-1");
    }

    @Test
    void onlyAssignedAgentOrAdminCanTransferTicket() {
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket(TicketStatus.IN_PROGRESS, "agent-2")));

        ApplicationException error = assertThrows(ApplicationException.class,
                () -> service().transfer("agent-1", Role.AGENT, "sector-1",
                        "ticket-1", "agent-3", null, null));

        assertEquals(403, error.status());
        verify(transfers, never()).findUser("agent-3");
    }

    @Test
    void closedTicketCannotBeTransferred() {
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket(TicketStatus.CLOSED, "agent-1")));

        ApplicationException error = assertThrows(ApplicationException.class,
                () -> service().transfer("agent-1", Role.AGENT, "sector-1",
                        "ticket-1", null, "sector-2", null));

        assertEquals(400, error.status());
        verify(transfers, never()).findSector("sector-2");
    }

    @Test
    void assignedAgentCanTransferTicketToActiveAgent() {
        TicketTransfer transfer = new TicketTransfer("transfer-1", null, "ticket-1", "agent-1",
                "agent-2", null, NOW, null, null, null);
        TicketView updatedView = new TicketView(ticket(TicketStatus.IN_PROGRESS, "agent-2"),
                null, null, null, null, List.of(), null, null);
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket(TicketStatus.IN_PROGRESS, "agent-1")));
        when(transfers.findUser("agent-2"))
                .thenReturn(Optional.of(new TicketTransferRepository.TransferUser("agent-2", "AGENT", true)));
        when(transfers.transferToUser("ticket-1", "agent-1", "agent-2", "agent-1", "handoff"))
                .thenReturn(transfer);
        when(tickets.findView("ticket-1", true, false)).thenReturn(Optional.of(updatedView));

        TicketTransferService.TransferResult result = service().transfer("agent-1", Role.AGENT, "sector-1",
                "ticket-1", "agent-2", null, "handoff");

        assertEquals("agent-2", result.ticket().ticket().agentId());
        assertEquals(transfer, result.transfer());
        verify(transfers).transferToUser("ticket-1", "agent-1", "agent-2", "agent-1", "handoff");
    }

    private TicketTransferService service() {
        return new TicketTransferService(transfers, ticketService, tickets, realtime);
    }

    private Ticket ticket(TicketStatus status, String agentId) {
        return new Ticket("ticket-1", "Ajuda", status, TicketPriority.MEDIUM, TicketChannel.WEB,
                "sector-1", "client-1", null, false, agentId, NOW, NOW, null);
    }
}
