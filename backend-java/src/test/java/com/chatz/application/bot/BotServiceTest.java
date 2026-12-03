package com.chatz.application.bot;

import com.chatz.domain.bot.BotRepository;
import com.chatz.application.realtime.RealtimeEventPort;
import com.chatz.domain.bot.BotRepository.Agent;
import com.chatz.domain.bot.Conversation;
import com.chatz.domain.contact.ContactRepository;
import com.chatz.domain.contact.ContactRepository.ContactUser;
import com.chatz.domain.message.Message;
import com.chatz.domain.message.MessageRepository;
import com.chatz.domain.sector.Sector;
import com.chatz.domain.ticket.Ticket;
import com.chatz.domain.ticket.TicketChannel;
import com.chatz.domain.ticket.TicketPriority;
import com.chatz.domain.ticket.TicketRepository;
import com.chatz.domain.ticket.TicketStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;

@ExtendWith(MockitoExtension.class)
class BotServiceTest {
    private static final String PHONE = "5511999999999";
    private static final Instant NOW = Instant.parse("2026-12-03T12:00:00Z");
    @Mock
    private BotRepository bot;
    @Mock
    private ContactRepository contacts;
    @Mock
    private TicketRepository tickets;
    @Mock
    private MessageRepository messages;
    @Mock
    private WhatsAppTextPort whatsapp;
    @Mock
    private RealtimeEventPort realtime;

    @Test
    void firstMessageCreatesConversationAndSendsSectorMenu() {
        Conversation conversation = new Conversation("conversation-1", PHONE, "WAITING_SECTOR", null, null);
        Sector sector = sector();
        when(bot.findConversation(PHONE)).thenReturn(Optional.empty());
        when(bot.createConversation(PHONE)).thenReturn(conversation);
        when(contacts.findByNormalizedPhone(PHONE)).thenReturn(Optional.empty());
        when(contacts.findClientByNormalizedPhone(PHONE))
                .thenReturn(Optional.of(new ContactUser("client-1", "CLIENT")));
        when(bot.findActiveSectors()).thenReturn(List.of(sector));

        BotService.BotReply result = service().process(PHONE, "oi", null);

        assertEquals("Olá! Bem-vindo ao chatZ 👋\n\nEscolha um setor:\n\n1️⃣ Suporte\n\nDigite o número da opção.",
                result.reply());
        verify(whatsapp).sendText(PHONE, result.reply());
    }

    @Test
    void selectingAgentCreatesWaitingTicketAndMovesConversationToAttendanceQueue() {
        Conversation conversation = new Conversation("conversation-1", PHONE, "WAITING_AGENT", "sector-1", null);
        Agent agent = new Agent("agent-1", "João");
        Ticket ticket = new Ticket("ticket-1", "Atendimento WhatsApp - 03/12, 12:00",
                TicketStatus.WAITING, TicketPriority.MEDIUM, TicketChannel.WHATSAPP, "sector-1",
                "client-1", "agent-1", false, null, NOW, NOW, null);
        when(bot.findConversation(PHONE)).thenReturn(Optional.of(conversation));
        when(bot.findSector("sector-1")).thenReturn(Optional.of(sector()));
        when(bot.findActiveAgents("sector-1")).thenReturn(List.of(agent));
        when(contacts.findByNormalizedPhone(PHONE)).thenReturn(Optional.empty());
        when(contacts.findClientByNormalizedPhone(PHONE))
                .thenReturn(Optional.of(new ContactUser("client-1", "CLIENT")));
        when(tickets.createIncomingConversation(anyString(),
                eq("sector-1"), eq("client-1"), eq("agent-1"), eq(false))).thenReturn(ticket);

        BotService.BotReply result = service().process(PHONE, "1", null);

        assertEquals("ticket-1", result.ticketId());
        verify(tickets).createIncomingConversation(anyString(),
                eq("sector-1"), eq("client-1"), eq("agent-1"), eq(false));
        verify(bot).updateConversation("conversation-1", "WAITING_ATTENDANCE", "sector-1", "ticket-1");
        verify(whatsapp).sendText(PHONE, result.reply());
    }

    @Test
    void incomingAttendanceMessageNotifiesStaffAndRefreshesTicketList() {
        Conversation conversation = new Conversation(
                "conversation-1", PHONE, "IN_ATTENDANCE", "sector-1", "ticket-1");
        Ticket ticket = new Ticket("ticket-1", "Atendimento WhatsApp",
                TicketStatus.IN_PROGRESS, TicketPriority.MEDIUM, TicketChannel.WHATSAPP, "sector-1",
                "client-1", null, false, "agent-1", NOW, NOW, null);
        Message message = new Message("message-1", "Olá", false, null, "ticket-1", "client-1",
                NOW, new Message.Sender("client-1", "Cliente", null, "CLIENT", null));
        when(bot.findConversation(PHONE)).thenReturn(Optional.of(conversation));
        when(tickets.findById("ticket-1")).thenReturn(Optional.of(ticket));
        when(messages.create("ticket-1", "client-1", "Olá", null)).thenReturn(message);

        BotService.BotReply result = service().process(PHONE, "Olá", null);

        assertEquals("ticket-1", result.ticketId());
        verify(realtime).emitToTicket("ticket-1", "message:new", message);
        verify(realtime).emitToTicketStaff("ticket-1", "message:new", message);
        verify(realtime).emitToSector("sector-1", "ticket:updated", Map.of("id", "ticket-1"));
    }

    private BotService service() {
        return new BotService(bot, contacts, tickets, messages, whatsapp, realtime, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private Sector sector() {
        return new Sector("sector-1", "Suporte", "suporte", null, true, NOW, NOW);
    }
}
