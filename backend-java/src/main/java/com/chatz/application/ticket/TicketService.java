package com.chatz.application.ticket;

import com.chatz.application.ApplicationException;
import com.chatz.application.performance.TicketRatingService;
import com.chatz.application.realtime.RealtimeEventPort;
import com.chatz.domain.auth.Role;
import com.chatz.domain.ticket.Ticket;
import com.chatz.domain.ticket.TicketPriority;
import com.chatz.domain.ticket.TicketRepository;
import com.chatz.domain.ticket.TicketRepository.TicketFilter;
import com.chatz.domain.ticket.TicketStatus;
import com.chatz.domain.ticket.TicketView;
import com.chatz.domain.ticket.TicketHistoryView;
import com.chatz.domain.ticket.TicketRepository.TicketHistoryFilter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Service
public class TicketService {
    private final TicketRepository tickets;
    private final TicketRatingService ticketRatings;
    private final RealtimeEventPort realtime;
    private final Clock clock;

    public TicketService(TicketRepository tickets, TicketRatingService ticketRatings,
                         RealtimeEventPort realtime, Clock clock) {
        this.tickets = tickets;
        this.ticketRatings = ticketRatings;
        this.realtime = realtime;
        this.clock = clock;
    }

    public TicketView create(String userId, Role role, String subject, String priority, String sectorId) {
        if (role != Role.CLIENT) {
            throw new ApplicationException("Apenas clientes podem abrir tickets", 403);
        }
        if (subject == null || subject.length() < 3) {
            throw new ApplicationException("Assunto muito curto", 400);
        }
        if (subject.length() > 120) {
            throw new ApplicationException("Assunto muito longo", 400);
        }
        if (sectorId == null || sectorId.isBlank()) {
            throw new ApplicationException("Setor obrigatório", 400);
        }
        TicketPriority parsedPriority = priority == null ? null : parsePriority(priority);
        Ticket created = tickets.create(subject, parsedPriority, sectorId, userId);
        TicketView result = tickets.findView(created.id(), false, false)
                .orElseThrow(() -> new ApplicationException("Ticket não encontrado", 404));
        realtime.emitToSector(created.sectorId(), "ticket:new", java.util.Map.of("id", created.id()));
        if (created.requestedAgentId() != null) {
            realtime.emitToUser(created.requestedAgentId(), "ticket:new", result);
        }
        return result;
    }

    public List<TicketView> list(String userId, Role role, String sectorId,
                                 String status, String priority, String filterSectorId, boolean mine) {
        TicketStatus parsedStatus = status == null ? null : parseStatus(status);
        TicketPriority parsedPriority = priority == null ? null : parsePriority(priority);
        return tickets.findViews(new TicketFilter(userId, role, sectorId, parsedStatus,
                parsedPriority, filterSectorId, mine));
    }

    public List<TicketHistoryView> listHistory(String userId, Role role, String query, String agentId) {
        String normalizedQuery = query == null ? null : query.trim();
        if (normalizedQuery != null && normalizedQuery.length() > 100) {
            throw new ApplicationException("Dados inválidos", 400);
        }
        String normalizedAgentId = agentId == null ? null : agentId.trim();
        if (agentId != null && normalizedAgentId.isEmpty()) {
            throw new ApplicationException("Dados inválidos", 400);
        }
        if (role != Role.AGENT && role != Role.ADMIN) {
            throw new ApplicationException("Histórico disponível apenas para a equipe", 403);
        }
        return tickets.findHistoryViews(new TicketHistoryFilter(
                userId, role, role == Role.ADMIN ? normalizedAgentId : null,
                normalizedQuery == null || normalizedQuery.isEmpty() ? null : normalizedQuery));
    }

    public TicketView get(String userId, Role role, String sectorId, String id) {
        Ticket ticket = find(id);
        if (!canView(userId, role, sectorId, ticket) && !tickets.isParticipant(id, userId)) {
            throw new ApplicationException("Sem permissão para ver este ticket", 403);
        }
        return tickets.findView(id, role != Role.CLIENT, false)
                .orElseThrow(() -> new ApplicationException("Ticket não encontrado", 404));
    }

    @Transactional
    public TicketView assign(String userId, Role role, String sectorId, String id) {
        Ticket ticket = find(id);
        if (!canAssign(userId, role, sectorId, ticket)) {
            if (role == Role.AGENT && ticket.agentId() != null) {
                throw new ApplicationException("Este ticket já foi assumido", 409);
            }
            throw new ApplicationException("Você só pode assumir tickets disponíveis no seu setor", 403);
        }
        if (role == Role.AGENT) {
            if (sectorId == null || sectorId.isBlank()) {
                throw new ApplicationException("Seu usuário não está vinculado a um setor", 403);
            }
            if (tickets.claimForAgent(id, userId, sectorId, ticket.requestedAgentId()) == 0) {
                throw new ApplicationException("Este ticket já foi assumido ou não está mais disponível", 409);
            }
        } else {
            tickets.assignByAdmin(id, userId);
        }
        TicketView updated = tickets.findView(id, false, false)
                .orElseThrow(() -> new ApplicationException("Ticket não encontrado", 404));
        realtime.removeUnauthorizedTicketRoomMembers(id);
        realtime.emitToSector(ticket.sectorId(), "ticket:assigned", java.util.Map.of("id", id));
        realtime.emitToUser(userId, "ticket:assigned", updated);
        return updated;
    }

    public TicketView updateStatus(String userId, Role role, String sectorId, String id, String status) {
        Ticket ticket = find(id);
        boolean participant = tickets.isParticipant(id, userId);
        if (!canModify(userId, role, ticket) && !participant) {
            throw new ApplicationException("Sem permissão para alterar este ticket", 403);
        }
        TicketStatus target = parseStatus(status);
        boolean closed = target == TicketStatus.CLOSED || target == TicketStatus.RESOLVED;
        Instant closedAt = closed ? Instant.now(clock) : null;
        tickets.updateStatus(id, target, closedAt);
        if (closedAt != null) {
            ticketRatings.request(id, closedAt);
        }
        TicketView updated = tickets.findView(id, false, false)
                .orElseThrow(() -> new ApplicationException("Ticket não encontrado", 404));
        realtime.emitToSector(ticket.sectorId(), "ticket:updated", java.util.Map.of("id", id));
        realtime.emitToTicket(id, "ticket:updated", updated);
        return updated;
    }

    public TicketView updatePriority(String userId, Role role, String sectorId, String id, String priority) {
        Ticket ticket = find(id);
        boolean participant = tickets.isParticipant(id, userId);
        if (!canModify(userId, role, ticket) && !participant) {
            throw new ApplicationException("Sem permissão para alterar este ticket", 403);
        }
        tickets.updatePriority(id, parsePriority(priority));
        TicketView updated = tickets.findView(id, false, false)
                .orElseThrow(() -> new ApplicationException("Ticket não encontrado", 404));
        realtime.emitToSector(ticket.sectorId(), "ticket:updated", java.util.Map.of("id", id));
        realtime.emitToTicket(id, "ticket:updated", updated);
        return updated;
    }

    private Ticket find(String id) {
        return tickets.findById(id).orElseThrow(() -> new ApplicationException("Ticket não encontrado", 404));
    }

    private boolean canView(String userId, Role role, String sectorId, Ticket ticket) {
        if (role == Role.ADMIN) {
            return true;
        }
        if (role == Role.CLIENT) {
            return ticket.clientId().equals(userId);
        }
        return role == Role.AGENT && (userId.equals(ticket.agentId())
                || ticket.agentId() == null
                && ticket.status() == TicketStatus.WAITING
                && sectorId != null
                && sectorId.equals(ticket.sectorId())
                && (ticket.requestedAgentId() == null || userId.equals(ticket.requestedAgentId())));
    }

    private boolean canAssign(String userId, Role role, String sectorId, Ticket ticket) {
        if (role == Role.ADMIN) {
            return true;
        }
        return role == Role.AGENT
                && ticket.agentId() == null
                && ticket.status() == TicketStatus.WAITING
                && sectorId != null
                && sectorId.equals(ticket.sectorId())
                && (ticket.requestedAgentId() == null || userId.equals(ticket.requestedAgentId()));
    }

    private boolean canModify(String userId, Role role, Ticket ticket) {
        return role == Role.ADMIN || role == Role.AGENT && userId.equals(ticket.agentId());
    }

    private TicketStatus parseStatus(String value) {
        try {
            return TicketStatus.valueOf(value);
        } catch (RuntimeException exception) {
            throw new ApplicationException("Dados inválidos", 400);
        }
    }

    private TicketPriority parsePriority(String value) {
        try {
            return TicketPriority.valueOf(value);
        } catch (RuntimeException exception) {
            throw new ApplicationException("Dados inválidos", 400);
        }
    }
}
