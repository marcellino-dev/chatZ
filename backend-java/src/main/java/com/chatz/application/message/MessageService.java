package com.chatz.application.message;

import com.chatz.application.ApplicationException;
import com.chatz.application.message.DeliveryException;
import com.chatz.application.ticket.TicketService;
import com.chatz.application.realtime.RealtimeEventPort;
import com.chatz.domain.auth.Role;
import com.chatz.domain.message.Message;
import com.chatz.domain.message.MessageAttachment;
import com.chatz.domain.message.MessageRepository;
import com.chatz.domain.ticket.Ticket;
import com.chatz.domain.ticket.TicketRepository;
import com.chatz.domain.ticket.TicketStatus;
import com.chatz.domain.ticket.TicketView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class MessageService {
    private static final Logger LOGGER = LoggerFactory.getLogger(MessageService.class);
    private static final String DELIVERY_WARNING =
            "Mensagem registrada no chat, mas não foi possível enviá-la ao WhatsApp. Verifique a conexão da instância.";

    private final MessageRepository messages;
    private final TicketRepository tickets;
    private final TicketService ticketService;
    private final WhatsAppDeliveryPort whatsapp;
    private final RealtimeEventPort realtime;

    public MessageService(MessageRepository messages, TicketRepository tickets,
                          TicketService ticketService, WhatsAppDeliveryPort whatsapp,
                          RealtimeEventPort realtime) {
        this.messages = messages;
        this.tickets = tickets;
        this.ticketService = ticketService;
        this.whatsapp = whatsapp;
        this.realtime = realtime;
    }

    public List<Message> list(String userId, Role role, String sectorId, String ticketId) {
        ticketService.get(userId, role, sectorId, ticketId);
        return messages.findByTicket(ticketId);
    }

    public ReadResult markRead(String userId, Role role, String sectorId, String ticketId) {
        ticketService.get(userId, role, sectorId, ticketId);
        String senderRole = Role.CLIENT.name();
        boolean excludeRole = role == Role.CLIENT;
        List<String> unreadIds = messages.findUnreadIdsBySenderRole(ticketId, senderRole, excludeRole);
        if (unreadIds.isEmpty()) {
            return new ReadResult(List.of());
        }
        List<String> updatedIds = messages.markRead(ticketId, unreadIds);
        if (updatedIds.size() != unreadIds.size()) {
            updatedIds = messages.findReadIds(ticketId, unreadIds);
        }
        if (!updatedIds.isEmpty()) {
            realtime.emitToTicket(ticketId, "messages:read", java.util.Map.of(
                    "ticketId", ticketId, "messageIds", updatedIds, "readerId", userId));
        }
        return new ReadResult(updatedIds);
    }

    public SendResult send(String userId, Role role, String sectorId, String ticketId,
                           String content, MessageAttachment attachment) {
        if (content == null || content.length() > 2000) {
            throw new ApplicationException("Dados inválidos", 400);
        }
        validateAttachment(attachment);
        TicketView ticketView = ticketService.get(userId, role, sectorId, ticketId);
        Ticket ticket = tickets.findById(ticketId)
                .orElseThrow(() -> new ApplicationException("Ticket não encontrado", 404));

        if (role == Role.CLIENT) {
            if (!ticket.clientId().equals(userId)) {
                throw new ApplicationException("Sem permissão", 403);
            }
            if (!isOpen(ticket.status())) {
                throw new ApplicationException("Este atendimento foi encerrado", 409);
            }
        } else if (role == Role.AGENT && !userId.equals(ticket.agentId())
                && !tickets.isParticipant(ticketId, userId)) {
            throw new ApplicationException("Você não é o atendente nem participante deste ticket", 403);
        }

        Message message = messages.create(ticketId, userId, content, attachment);
        realtime.emitToTicket(ticketId, "message:new", message);
        realtime.emitToSector(ticket.sectorId(), "ticket:updated", java.util.Map.of("id", ticket.id()));
        for (var participant : ticketView.participants()) {
            if (!participant.userId().equals(userId)) {
                realtime.emitToUser(participant.userId(), "message:new", message);
            }
        }
        if (ticket.agentId() != null && !ticket.agentId().equals(userId)) {
            realtime.emitToUser(ticket.agentId(), "message:new", message);
        }
        String phone = ticketView.client() == null ? null : ticketView.client().phone();
        if (role != Role.CLIENT && phone != null && !phone.isBlank()) {
            try {
                whatsapp.deliver(phone, message.sender().name(), content, attachment);
            } catch (DeliveryException exception) {
                LOGGER.warn("WhatsApp delivery failed for ticket {}: {}", ticketId, exception.getMessage());
                return new SendResult(message, DELIVERY_WARNING);
            }
        }
        return new SendResult(message, null);
    }

    private boolean isOpen(TicketStatus status) {
        return status == TicketStatus.WAITING || status == TicketStatus.IN_PROGRESS
                || status == TicketStatus.TRANSFERRED;
    }

    private void validateAttachment(MessageAttachment attachment) {
        if (attachment == null) {
            return;
        }
        if (attachment.url() == null || attachment.filename() == null || attachment.originalName() == null
                || attachment.mimetype() == null || attachment.type() == null) {
            throw new ApplicationException("Dados inválidos", 400);
        }
        if (!List.of("image", "video", "audio", "document").contains(attachment.type())) {
            throw new ApplicationException("Dados inválidos", 400);
        }
        if (Boolean.TRUE.equals(attachment.sticker())
                && (!"image".equals(attachment.type()) || !attachment.mimetype().startsWith("image/"))) {
            throw new ApplicationException("A figurinha deve ter formato de imagem", 400);
        }
    }

    public record ReadResult(List<String> messageIds) {
    }

    public record SendResult(Message message, String deliveryWarning) {
    }
}
