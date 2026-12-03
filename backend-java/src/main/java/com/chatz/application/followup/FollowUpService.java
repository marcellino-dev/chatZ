package com.chatz.application.followup;

import com.chatz.application.ApplicationException;
import com.chatz.application.ticket.TicketService;
import com.chatz.domain.auth.Role;
import com.chatz.domain.followup.FollowUp;
import com.chatz.domain.followup.FollowUpRepository;
import com.chatz.domain.followup.FollowUpView;
import com.chatz.domain.ticket.Ticket;
import com.chatz.domain.ticket.TicketStatus;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

@Service
public class FollowUpService {
    private final FollowUpRepository followUps;
    private final TicketService tickets;
    private final Clock clock;

    public FollowUpService(FollowUpRepository followUps, TicketService tickets, Clock clock) {
        this.followUps = followUps;
        this.tickets = tickets;
        this.clock = clock;
    }

    public List<FollowUpView> list(String userId, String sectorId, Role role,
                                   String ticketId, boolean includeClosed) {
        return followUps.findByCreator(userId, ticketId, includeClosed, userId).stream()
                .map(view -> withAccess(view, userId, role, sectorId)).toList();
    }

    public long overdueCount(String userId) {
        return followUps.countOverdue(userId, Instant.now(clock));
    }

    public FollowUpView create(String userId, String sectorId, Role role,
                               String ticketId, Instant scheduledAt, String note) {
        validateFutureDate(scheduledAt);
        validateNote(note);
        tickets.get(userId, role, sectorId, ticketId);
        FollowUp created = followUps.create(ticketId, userId, scheduledAt, normalizeNote(note));
        return followUps.findView(created.id(), userId)
                .map(view -> withAccess(view, userId, role, sectorId))
                .orElseThrow(() -> new ApplicationException("Follow-up não encontrado", 404));
    }

    public FollowUpView update(String userId, String sectorId, Role role, String id,
                               Instant scheduledAt, boolean scheduledAtProvided,
                               String note, boolean noteProvided) {
        FollowUp current = getOwnedOpen(userId, id);
        if (scheduledAtProvided) {
            validateFutureDate(scheduledAt);
        }
        if (noteProvided) {
            validateNote(note);
        }
        int changed = followUps.update(id, userId, scheduledAt, scheduledAtProvided,
                noteProvided ? normalizeNote(note) : null, noteProvided);
        if (changed == 0) {
            throw new ApplicationException("Este follow-up já foi encerrado", 409);
        }
        return followUps.findView(current.id(), userId)
                .map(view -> withAccess(view, userId, role, sectorId))
                .orElseThrow(() -> new ApplicationException("Follow-up não encontrado", 404));
    }

    public FollowUpView complete(String userId, String sectorId, Role role, String id) {
        return close(userId, sectorId, role, id, true);
    }

    public FollowUpView cancel(String userId, String sectorId, Role role, String id) {
        return close(userId, sectorId, role, id, false);
    }

    private FollowUpView close(String userId, String sectorId, Role role, String id, boolean completed) {
        FollowUp current = getOwnedOpen(userId, id);
        Instant now = Instant.now(clock);
        int changed = completed ? followUps.complete(id, userId, now) : followUps.cancel(id, userId, now);
        if (changed == 0) {
            throw new ApplicationException("Este follow-up já foi encerrado", 409);
        }
        return followUps.findView(current.id(), userId)
                .map(view -> withAccess(view, userId, role, sectorId))
                .orElseThrow(() -> new ApplicationException("Follow-up não encontrado", 404));
    }

    private FollowUp getOwnedOpen(String userId, String id) {
        FollowUp followUp = followUps.findById(id)
                .orElseThrow(() -> new ApplicationException("Follow-up não encontrado", 404));
        if (!followUp.creatorId().equals(userId)) {
            throw new ApplicationException("Você só pode alterar seus próprios follow-ups", 403);
        }
        if (followUp.completedAt() != null || followUp.cancelledAt() != null) {
            throw new ApplicationException("Este follow-up já foi encerrado", 409);
        }
        return followUp;
    }

    private FollowUpView withAccess(FollowUpView view, String userId, Role role, String sectorId) {
        Ticket ticket = view.ticket();
        boolean canOpen = role == Role.ADMIN
                || role == Role.CLIENT && ticket.clientId().equals(userId)
                || role == Role.AGENT && (userId.equals(ticket.agentId()) || view.participant()
                || ticket.agentId() == null && ticket.status() == TicketStatus.WAITING
                && sectorId != null && sectorId.equals(ticket.sectorId())
                && (ticket.requestedAgentId() == null || userId.equals(ticket.requestedAgentId())));
        return new FollowUpView(view.followUp(), ticket, view.clientName(), view.clientPhone(),
                view.clientProfilePictureUrl(), view.agentName(), view.participant(), canOpen);
    }

    private void validateFutureDate(Instant scheduledAt) {
        if (scheduledAt == null || !scheduledAt.isAfter(Instant.now(clock))) {
            throw new ApplicationException("O follow-up deve ser agendado para um horário futuro", 400);
        }
    }

    private void validateNote(String note) {
        if (note != null && note.trim().length() > 1000) {
            throw new ApplicationException("A observação deve ter no máximo 1000 caracteres", 400);
        }
    }

    private String normalizeNote(String note) {
        if (note == null) {
            return null;
        }
        String value = note.trim();
        return value.isEmpty() ? null : value;
    }
}
