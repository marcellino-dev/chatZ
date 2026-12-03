package com.chatz.application.ticket;

import com.chatz.application.ApplicationException;
import com.chatz.application.realtime.RealtimeEventPort;
import com.chatz.domain.auth.Role;
import com.chatz.domain.ticket.Ticket;
import com.chatz.domain.ticket.TicketChannel;
import com.chatz.domain.ticket.TicketCollaborationRepository;
import com.chatz.domain.ticket.TicketNote;
import com.chatz.domain.ticket.TicketRepository;
import com.chatz.domain.ticket.TicketStatus;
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
class TicketCollaborationServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-03T12:00:00Z");

    @Mock
    private TicketRepository tickets;
    @Mock
    private TicketCollaborationRepository collaboration;
    @Mock
    private TicketService ticketService;
    @Mock
    private RealtimeEventPort realtime;

    @Test
    void participantMustBeAnActiveStaffUser() {
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket(TicketStatus.IN_PROGRESS, "agent-1")));
        when(collaboration.findParticipantUser("client-2")).thenReturn(Optional.of(
                new TicketCollaborationRepository.ParticipantUser(
                        "client-2", "Cliente", "cliente@example.com", "CLIENT", true)));

        ApplicationException error = assertThrows(ApplicationException.class,
                () -> service().addParticipant("agent-1", Role.AGENT, "ticket-1", "client-2"));

        assertEquals(400, error.status());
        verify(collaboration, never()).addParticipant("ticket-1", "client-2", "agent-1");
    }

    @Test
    void notesAreOnlyCreatedForOpenTicketsAndContentIsTrimmed() {
        when(ticketService.get("agent-1", Role.AGENT, "sector-1", "ticket-1"))
                .thenReturn(view(ticket(TicketStatus.IN_PROGRESS, "agent-1")));
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket(TicketStatus.IN_PROGRESS, "agent-1")));
        TicketNote note = new TicketNote("note-1", "Nota", "ticket-1", "agent-1", NOW, NOW,
                new TicketNote.Author("agent-1", "Atendente", "AGENT"));
        when(collaboration.createNote("ticket-1", "agent-1", "Nota")).thenReturn(note);

        TicketNote result = service().createNote("agent-1", Role.AGENT, "sector-1", "ticket-1", "  Nota  ");

        assertEquals("Nota", result.content());
        verify(collaboration).createNote("ticket-1", "agent-1", "Nota");
        verify(realtime).emitToTicketStaff("ticket-1", "ticket:note-created", note);
    }

    @Test
    void notesCannotBeCreatedAfterTicketIsClosed() {
        when(ticketService.get("agent-1", Role.AGENT, "sector-1", "ticket-1"))
                .thenReturn(view(ticket(TicketStatus.CLOSED, "agent-1")));
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket(TicketStatus.CLOSED, "agent-1")));

        ApplicationException error = assertThrows(ApplicationException.class,
                () -> service().createNote("agent-1", Role.AGENT, "sector-1", "ticket-1", "Nota"));

        assertEquals(409, error.status());
        verify(collaboration, never()).createNote("ticket-1", "agent-1", "Nota");
    }

    @Test
    void agentsCannotEditAnotherAgentsNote() {
        when(ticketService.get("agent-2", Role.AGENT, "sector-1", "ticket-1"))
                .thenReturn(view(ticket(TicketStatus.IN_PROGRESS, "agent-1")));
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket(TicketStatus.IN_PROGRESS, "agent-1")));
        when(collaboration.findNote("ticket-1", "note-1")).thenReturn(Optional.of(
                new TicketNote("note-1", "Original", "ticket-1", "agent-1", NOW, NOW,
                        new TicketNote.Author("agent-1", "Atendente", "AGENT"))));

        ApplicationException error = assertThrows(ApplicationException.class,
                () -> service().updateNote("agent-2", Role.AGENT, "sector-1", "ticket-1", "note-1", "Alterada"));

        assertEquals(403, error.status());
        verify(collaboration, never()).updateNote("ticket-1", "note-1", "Alterada");
    }

    private TicketCollaborationService service() {
        return new TicketCollaborationService(tickets, collaboration, ticketService, realtime);
    }

    private Ticket ticket(TicketStatus status, String agentId) {
        return new Ticket("ticket-1", "Ajuda", status, com.chatz.domain.ticket.TicketPriority.MEDIUM,
                TicketChannel.WEB, "sector-1", "client-1", null, false, agentId, NOW, NOW, null);
    }

    private TicketView view(Ticket ticket) {
        return new TicketView(ticket, null, null, null, null, List.of(), null, null);
    }
}
