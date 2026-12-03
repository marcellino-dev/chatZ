package com.chatz.application.message;

import com.chatz.application.ApplicationException;
import com.chatz.application.message.DeliveryException;
import com.chatz.application.message.WhatsAppDeliveryPort;
import com.chatz.application.ticket.TicketService;
import com.chatz.application.realtime.RealtimeEventPort;
import com.chatz.domain.auth.Role;
import com.chatz.domain.message.Message;
import com.chatz.domain.message.MessageRepository;
import com.chatz.domain.ticket.Ticket;
import com.chatz.domain.ticket.TicketChannel;
import com.chatz.domain.ticket.TicketPriority;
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
class MessageServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-03T12:00:00Z");

    @Mock
    private MessageRepository messages;
    @Mock
    private TicketRepository tickets;
    @Mock
    private TicketService ticketService;
    @Mock
    private WhatsAppDeliveryPort whatsapp;
    @Mock
    private RealtimeEventPort realtime;

    @Test
    void clientCanSendToTheirOpenTicket() {
        when(ticketService.get("client-1", Role.CLIENT, null, "ticket-1"))
                .thenReturn(view(ticket(TicketStatus.WAITING, null)));
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket(TicketStatus.WAITING, null)));
        Message message = new Message("message-1", "Olá", false, null, "ticket-1", "client-1", NOW,
                new Message.Sender("client-1", "Cliente", null, "CLIENT", null));
        when(messages.create("ticket-1", "client-1", "Olá", null)).thenReturn(message);

        Message result = service().send("client-1", Role.CLIENT, null, "ticket-1", "Olá", null).message();

        assertEquals("Olá", result.content());
        verify(messages).create("ticket-1", "client-1", "Olá", null);
        verify(whatsapp, never()).deliver(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void clientCannotSendToClosedTicket() {
        when(ticketService.get("client-1", Role.CLIENT, null, "ticket-1"))
                .thenReturn(view(ticket(TicketStatus.CLOSED, null)));
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket(TicketStatus.CLOSED, null)));

        ApplicationException error = assertThrows(ApplicationException.class,
                () -> service().send("client-1", Role.CLIENT, null, "ticket-1", "Olá", null));

        assertEquals(409, error.status());
        verify(messages, never()).create("ticket-1", "client-1", "Olá", null);
    }

    @Test
    void agentMustBeAssignedOrParticipantToSend() {
        when(ticketService.get("agent-1", Role.AGENT, "sector-1", "ticket-1"))
                .thenReturn(view(ticket(TicketStatus.IN_PROGRESS, null)));
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket(TicketStatus.IN_PROGRESS, null)));
        when(tickets.isParticipant("ticket-1", "agent-1")).thenReturn(false);

        ApplicationException error = assertThrows(ApplicationException.class,
                () -> service().send("agent-1", Role.AGENT, "sector-1", "ticket-1", "Oi", null));

        assertEquals(403, error.status());
        verify(messages, never()).create("ticket-1", "agent-1", "Oi", null);
    }

    @Test
    void clientReadMarksOnlyMessagesFromStaff() {
        when(ticketService.get("client-1", Role.CLIENT, null, "ticket-1"))
                .thenReturn(view(ticket(TicketStatus.WAITING, null)));
        when(messages.findUnreadIdsBySenderRole("ticket-1", "CLIENT", true)).thenReturn(List.of("message-2"));
        when(messages.markRead("ticket-1", List.of("message-2"))).thenReturn(List.of("message-2"));

        MessageService.ReadResult result = service().markRead("client-1", Role.CLIENT, null, "ticket-1");

        assertEquals(List.of("message-2"), result.messageIds());
    }

    @Test
    void failedWhatsAppDeliveryKeepsTheChatMessageAndReturnsWarning() {
        Ticket openTicket = ticket(TicketStatus.IN_PROGRESS, "agent-1");
        TicketView view = new TicketView(openTicket, null,
                new TicketView.UserRef("client-1", "Cliente", null, null, "5511999999999", "CLIENT", null),
                null, null, List.of(), null, null);
        when(ticketService.get("agent-1", Role.AGENT, "sector-1", "ticket-1")).thenReturn(view);
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(openTicket));
        Message message = new Message("message-1", "Olá", false, null, "ticket-1", "agent-1", NOW,
                new Message.Sender("agent-1", "Atendente", null, "AGENT", null));
        when(messages.create("ticket-1", "agent-1", "Olá", null)).thenReturn(message);
        org.mockito.Mockito.doThrow(new DeliveryException("unavailable"))
                .when(whatsapp).deliver("5511999999999", "Atendente", "Olá", null);

        MessageService.SendResult result = service().send(
                "agent-1", Role.AGENT, "sector-1", "ticket-1", "Olá", null);

        assertEquals(message, result.message());
        assertEquals("Mensagem registrada no chat, mas não foi possível enviá-la ao WhatsApp. Verifique a conexão da instância.",
                result.deliveryWarning());
    }

    private MessageService service() {
        return new MessageService(messages, tickets, ticketService, whatsapp, realtime);
    }

    private Ticket ticket(TicketStatus status, String agentId) {
        return new Ticket("ticket-1", "Ajuda", status, TicketPriority.MEDIUM, TicketChannel.WEB,
                "sector-1", "client-1", null, false, agentId, NOW, NOW, null);
    }

    private TicketView view(Ticket ticket) {
        return new TicketView(ticket, null, null, null, null, List.of(), null, null);
    }
}
