package com.chatz.application.bot;

import com.chatz.application.ApplicationException;
import com.chatz.application.realtime.RealtimeEventPort;
import com.chatz.domain.bot.BotRepository;
import com.chatz.domain.bot.BotRepository.Agent;
import com.chatz.domain.bot.Conversation;
import com.chatz.domain.contact.Contact;
import com.chatz.domain.contact.ContactRepository;
import com.chatz.domain.contact.ContactRepository.ContactUser;
import com.chatz.domain.message.Message;
import com.chatz.domain.message.MessageAttachment;
import com.chatz.domain.message.MessageRepository;
import com.chatz.domain.sector.Sector;
import com.chatz.domain.ticket.Ticket;
import com.chatz.domain.ticket.TicketRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

@Service
public class BotService {
    private static final String INVALID_OPTION = "❌ Opção inválida. Digite um dos números do menu.";
    private static final String BACK_TO_MENU = "↩️ Voltando ao menu inicial...";
    private static final String ALREADY_IN_ATTENDANCE =
            "⏳ Você já tem um atendimento em andamento. Aguarde a resposta do atendente.";
    private final BotRepository bot;
    private final ContactRepository contacts;
    private final TicketRepository tickets;
    private final MessageRepository messages;
    private final WhatsAppTextPort whatsapp;
    private final RealtimeEventPort realtime;
    private final Clock clock;

    public BotService(BotRepository bot, ContactRepository contacts, TicketRepository tickets,
                      MessageRepository messages, WhatsAppTextPort whatsapp,
                      RealtimeEventPort realtime, Clock clock) {
        this.bot = bot;
        this.contacts = contacts;
        this.tickets = tickets;
        this.messages = messages;
        this.whatsapp = whatsapp;
        this.realtime = realtime;
        this.clock = clock;
    }

    public BotReply process(String rawPhone, String rawMessage, MessageAttachment attachment) {
        String phone = normalizePhone(rawPhone);
        String message = rawMessage == null ? "" : rawMessage.trim();
        Conversation conversation = bot.findConversation(phone).orElse(null);
        if (conversation == null) {
            conversation = bot.createConversation(phone);
            ensureClientUser(phone);
            String reply = sectorMenu();
            whatsapp.sendText(phone, reply);
            return new BotReply(reply, null);
        }

        if ("IN_ATTENDANCE".equals(conversation.state()) && attachment != null) {
            return handleInAttendance(conversation, message, attachment);
        }
        return switch (conversation.state()) {
            case "WAITING_SECTOR" -> {
                BotReply result = handleSectorChoice(conversation, message);
                sendIfPresent(phone, result.reply());
                yield result;
            }
            case "WAITING_AGENT" -> {
                BotReply result = handleAgentChoice(conversation, message);
                sendIfPresent(phone, result.reply());
                yield result;
            }
            case "WAITING_ATTENDANCE" -> {
                whatsapp.sendText(phone, ALREADY_IN_ATTENDANCE);
                yield new BotReply(ALREADY_IN_ATTENDANCE, conversation.ticketId());
            }
            case "IN_ATTENDANCE" -> handleInAttendance(conversation, message, attachment);
            case "CLOSED" -> resetAndShowMenu(conversation, phone);
            default -> resetAndShowMenu(conversation, phone);
        };
    }

    public void prepareIncomingClient(String phone) {
        ensureClientUser(normalizePhone(phone));
    }

    private BotReply handleSectorChoice(Conversation conversation, String message) {
        List<Sector> sectors = bot.findActiveSectors();
        int index = parseChoice(message) - 1;
        if (index < 0 || index >= sectors.size()) {
            return new BotReply(INVALID_OPTION + "\n\n" + sectorMenu(), null);
        }
        Sector chosen = sectors.get(index);
        List<Agent> agents = bot.findActiveAgents(chosen.id());
        bot.updateConversation(conversation.id(), "WAITING_AGENT", chosen.id(), null);
        return new BotReply(agentMenu(chosen, agents), null);
    }

    private BotReply handleAgentChoice(Conversation conversation, String message) {
        if ("0".equals(message)) {
            bot.updateConversation(conversation.id(), "WAITING_SECTOR", null, null);
            return new BotReply(BACK_TO_MENU + "\n\n" + sectorMenu(), null);
        }
        if (conversation.sectorId() == null) {
            bot.updateConversation(conversation.id(), "WAITING_SECTOR", null, null);
            return new BotReply(sectorMenu(), null);
        }
        Sector sector = bot.findSector(conversation.sectorId()).orElse(null);
        if (sector == null) {
            bot.updateConversation(conversation.id(), "WAITING_SECTOR", null, null);
            return new BotReply(sectorMenu(), null);
        }

        List<Agent> agents = bot.findActiveAgents(sector.id());
        int index = parseChoice(message) - 1;
        boolean anyAgent = index == agents.size();
        if (!anyAgent && (index < 0 || index >= agents.size())) {
            return new BotReply(INVALID_OPTION + "\n\n" + agentMenu(sector, agents), null);
        }
        Agent requestedAgent = anyAgent ? null : agents.get(index);
        String clientId = ensureClientUser(conversation.phone());
        Instant now = Instant.now(clock);
        String subject = "Atendimento WhatsApp - " + DateTimeFormatter.ofPattern("dd/MM, HH:mm", Locale.forLanguageTag("pt-BR"))
                .withZone(ZoneId.systemDefault()).format(now);
        Ticket ticket = tickets.createIncomingConversation(subject, sector.id(), clientId,
                requestedAgent == null ? null : requestedAgent.id(), anyAgent);
        bot.updateConversation(conversation.id(), "WAITING_ATTENDANCE", sector.id(), ticket.id());
        realtime.emitToSector(ticket.sectorId(), "ticket:new", java.util.Map.of("id", ticket.id()));
        if (ticket.requestedAgentId() != null) {
            realtime.emitToUser(ticket.requestedAgentId(), "ticket:new", ticket);
        }
        String reply = ticketCreated(ticket.id(), sector.name(),
                requestedAgent == null ? null : requestedAgent.name());
        return new BotReply(reply, ticket.id());
    }

    private BotReply handleInAttendance(Conversation conversation, String message, MessageAttachment attachment) {
        if (conversation.ticketId() == null) {
            bot.updateConversation(conversation.id(), "WAITING_SECTOR", null, null);
            return new BotReply(sectorMenu(), null);
        }
        Ticket ticket = tickets.findById(conversation.ticketId()).orElse(null);
        if (ticket == null) {
            bot.updateConversation(conversation.id(), "WAITING_SECTOR", null, null);
            return new BotReply(sectorMenu(), null);
        }
        Message saved = messages.create(ticket.id(), ticket.clientId(), message, attachment);
        realtime.emitToTicket(ticket.id(), "message:new", saved);
        realtime.emitToTicketStaff(ticket.id(), "message:new", saved);
        realtime.emitToSector(ticket.sectorId(), "ticket:updated",
                java.util.Map.of("id", ticket.id()));
        String reply = ticket.agentId() == null ? ALREADY_IN_ATTENDANCE : "";
        return new BotReply(reply, ticket.id());
    }

    private BotReply resetAndShowMenu(Conversation conversation, String phone) {
        bot.updateConversation(conversation.id(), "WAITING_SECTOR", null, null);
        String reply = sectorMenu();
        whatsapp.sendText(phone, reply);
        return new BotReply(reply, null);
    }

    private String sectorMenu() {
        List<Sector> sectors = bot.findActiveSectors();
        if (sectors.isEmpty()) {
            return "😔 Nenhum setor disponível no momento. Tente novamente mais tarde.";
        }
        String lines = java.util.stream.IntStream.range(0, sectors.size())
                .mapToObj(index -> (index + 1) + "️⃣ " + sectors.get(index).name())
                .collect(java.util.stream.Collectors.joining("\n"));
        return String.join("\n", "Olá! Bem-vindo ao chatZ 👋", "", "Escolha um setor:", "", lines, "",
                "Digite o número da opção.");
    }

    private String agentMenu(Sector sector, List<Agent> agents) {
        String agentLines = java.util.stream.IntStream.range(0, agents.size())
                .mapToObj(index -> (index + 1) + "️⃣ " + agents.get(index).name())
                .collect(java.util.stream.Collectors.joining("\n"));
        String anyAgent = (agents.size() + 1) + "️⃣ Qualquer atendente do setor";
        String lines = agentLines.isEmpty() ? anyAgent : agentLines + "\n" + anyAgent;
        return String.join("\n", "Ótimo! Você escolheu *" + sector.name() + "*.", "",
                "Com quem deseja falar?", "", lines, "", "Digite o número. (ou 0 para voltar)");
    }

    private String ticketCreated(String ticketId, String sectorName, String agentName) {
        String assigned = agentName == null
                ? "🎧 Atendente: qualquer um do setor"
                : "🎧 Atendente: " + agentName;
        return String.join("\n", "✅ Pronto! Seu atendimento foi criado.", "",
                "🎫 Protocolo: #" + ticketId.substring(0, Math.min(8, ticketId.length())),
                "📋 Setor: " + sectorName, assigned, "", "Aguarde que já vamos te atender. 😊");
    }

    private String ensureClientUser(String phone) {
        String normalizedPhone = canonicalPhone(phone);
        Contact contact = contacts.findByNormalizedPhone(normalizedPhone).orElse(null);
        ContactUser client = contacts.findClientByNormalizedPhone(normalizedPhone).orElse(null);
        if (client == null) {
            String name = contact == null ? "Cliente " + phone.substring(Math.max(0, phone.length() - 4))
                    : contact.name();
            try {
                client = contacts.createClient(name, normalizedPhone, contact == null ? null : contact.company());
            } catch (DataIntegrityViolationException exception) {
                ContactUser conflict = contacts.findUserByNormalizedPhone(normalizedPhone).orElse(null);
                if (conflict == null || !"CLIENT".equals(conflict.role())) {
                    throw new ApplicationException("Esse telefone já está associado a outro usuário", 409, exception);
                }
                client = conflict;
            }
        }
        if (contact != null) {
            contacts.syncIdentity(contact, null);
        }
        return client.id();
    }

    private String normalizePhone(String phone) {
        if (phone == null) {
            throw new ApplicationException("Telefone inválido", 400);
        }
        return phone.replaceAll("\\D", "");
    }

    private String canonicalPhone(String phone) {
        String digits = normalizePhone(phone);
        return digits.length() == 10 || digits.length() == 11 ? "55" + digits : digits;
    }

    private int parseChoice(String message) {
        try {
            return Integer.parseInt(message);
        } catch (NumberFormatException exception) {
            return -1;
        }
    }

    private void sendIfPresent(String phone, String reply) {
        if (reply != null && !reply.isEmpty()) {
            whatsapp.sendText(phone, reply);
        }
    }

    public record BotReply(String reply, String ticketId) {
    }
}
