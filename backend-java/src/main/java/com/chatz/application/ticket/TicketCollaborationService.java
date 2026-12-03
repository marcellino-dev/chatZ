package com.chatz.application.ticket;

import com.chatz.application.ApplicationException;
import com.chatz.application.realtime.RealtimeEventPort;
import com.chatz.domain.auth.Role;
import com.chatz.domain.ticket.Ticket;
import com.chatz.domain.ticket.TicketCollaborationRepository;
import com.chatz.domain.ticket.TicketCollaborationRepository.ParticipantUser;
import com.chatz.domain.ticket.TicketNote;
import com.chatz.domain.ticket.TicketRepository;
import com.chatz.domain.ticket.TicketStatus;
import com.chatz.domain.ticket.TicketView.Participant;
import com.chatz.domain.ticket.TicketView.TagRef;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class TicketCollaborationService {
    private static final List<TicketStatus> OPEN_STATUSES =
            List.of(TicketStatus.WAITING, TicketStatus.IN_PROGRESS, TicketStatus.TRANSFERRED);

    private final TicketRepository tickets;
    private final TicketCollaborationRepository collaboration;
    private final TicketService ticketService;
    private final RealtimeEventPort realtime;

    public TicketCollaborationService(
            TicketRepository tickets,
            TicketCollaborationRepository collaboration,
            TicketService ticketService,
            RealtimeEventPort realtime
    ) {
        this.tickets = tickets;
        this.collaboration = collaboration;
        this.ticketService = ticketService;
        this.realtime = realtime;
    }

    public List<Participant> listParticipants(String userId, Role role, String sectorId, String ticketId) {
        ticketService.get(userId, role, sectorId, ticketId);
        return collaboration.findParticipants(ticketId);
    }

    public Participant addParticipant(String userId, Role role, String ticketId, String participantUserId) {
        Ticket ticket = findTicket(ticketId);
        assertResponsibleOrAdmin(userId, role, ticket);
        if (participantUserId.equals(userId)) {
            throw new ApplicationException("Você já é o atendente principal", 400);
        }

        ParticipantUser target = collaboration.findParticipantUser(participantUserId)
                .orElseThrow(() -> new ApplicationException("Usuário não encontrado", 404));
        if (!target.active()) {
            throw new ApplicationException("Usuário inativo", 400);
        }
        if (!Role.AGENT.name().equals(target.role()) && !Role.ADMIN.name().equals(target.role())) {
            throw new ApplicationException("Apenas atendentes podem ser adicionados", 400);
        }
        if (!collaboration.addParticipant(ticketId, participantUserId, userId)) {
            throw new ApplicationException("Este usuário já está participando", 409);
        }
        Participant participant = collaboration.findParticipant(ticketId, participantUserId)
                .orElseThrow(() -> new ApplicationException("Participante não encontrado", 404));
        realtime.emitToUser(participantUserId, "ticket:participant-added",
                java.util.Map.of("ticketId", ticketId, "participant", participant));
        realtime.emitToTicket(ticketId, "ticket:participant-added", participant);
        tickets.findView(ticketId, false, false).ifPresent(view ->
                realtime.emitToUser(participantUserId, "ticket:new", view));
        realtime.emitToSector(ticket.sectorId(), "ticket:updated", java.util.Map.of("id", ticketId));
        return participant;
    }

    public Map<String, Boolean> removeParticipant(String userId, Role role, String ticketId,
                                                  String participantUserId) {
        Ticket ticket = findTicket(ticketId);
        assertResponsibleOrAdmin(userId, role, ticket);
        if (collaboration.findParticipant(ticketId, participantUserId).isEmpty()) {
            throw new ApplicationException("Participante não encontrado", 404);
        }
        collaboration.removeParticipant(ticketId, participantUserId);
        realtime.removeUnauthorizedTicketRoomMembers(ticketId);
        realtime.emitToUser(participantUserId, "ticket:participant-removed", java.util.Map.of("ticketId", ticketId));
        realtime.emitToTicket(ticketId, "ticket:participant-removed",
                java.util.Map.of("ticketId", ticketId, "userId", participantUserId));
        realtime.emitToSector(ticket.sectorId(), "ticket:updated", java.util.Map.of("id", ticketId));
        return Map.of("ok", true);
    }

    public List<TicketNote> listNotes(String userId, Role role, String sectorId, String ticketId) {
        assertStaff(role);
        ticketService.get(userId, role, sectorId, ticketId);
        return collaboration.findNotes(ticketId);
    }

    public TicketNote createNote(String userId, Role role, String sectorId, String ticketId, String content) {
        assertStaff(role);
        String normalized = normalizeNote(content);
        Ticket ticket = getAccessibleTicket(userId, role, sectorId, ticketId);
        assertOpen(ticket);
        TicketNote note = collaboration.createNote(ticketId, userId, normalized);
        realtime.emitToTicketStaff(ticketId, "ticket:note-created", note);
        return note;
    }

    public TicketNote updateNote(String userId, Role role, String sectorId, String ticketId,
                                 String noteId, String content) {
        assertStaff(role);
        String normalized = normalizeNote(content);
        Ticket ticket = getAccessibleTicket(userId, role, sectorId, ticketId);
        assertOpen(ticket);
        TicketNote note = collaboration.findNote(ticketId, noteId)
                .orElseThrow(() -> new ApplicationException("Nota não encontrada", 404));
        if (!note.authorId().equals(userId)) {
            throw new ApplicationException("Você só pode editar suas próprias notas", 403);
        }
        TicketNote updated = collaboration.updateNote(ticketId, noteId, normalized);
        realtime.emitToTicketStaff(ticketId, "ticket:note-updated", updated);
        return updated;
    }

    public Map<String, Boolean> deleteNote(String userId, Role role, String sectorId,
                                           String ticketId, String noteId) {
        assertStaff(role);
        Ticket ticket = getAccessibleTicket(userId, role, sectorId, ticketId);
        assertOpen(ticket);
        TicketNote note = collaboration.findNote(ticketId, noteId)
                .orElseThrow(() -> new ApplicationException("Nota não encontrada", 404));
        if (!note.authorId().equals(userId)) {
            throw new ApplicationException("Você só pode excluir suas próprias notas", 403);
        }
        collaboration.deleteNote(ticketId, noteId);
        realtime.emitToTicketStaff(ticketId, "ticket:note-deleted",
                java.util.Map.of("ticketId", ticketId, "noteId", noteId));
        return Map.of("ok", true);
    }

    public List<TagRef> addTag(String userId, Role role, String sectorId, String ticketId, String tagId) {
        assertStaff(role);
        ticketService.get(userId, role, sectorId, ticketId);
        if (!collaboration.tagExists(tagId)) {
            throw new ApplicationException("Etiqueta não encontrada", 404);
        }
        collaboration.addTag(ticketId, tagId);
        List<TagRef> tags = collaboration.findTags(ticketId);
        realtime.emitToTicketStaff(ticketId, "ticket:tags-updated", tags);
        return tags;
    }

    public List<TagRef> removeTag(String userId, Role role, String sectorId, String ticketId, String tagId) {
        assertStaff(role);
        ticketService.get(userId, role, sectorId, ticketId);
        collaboration.removeTag(ticketId, tagId);
        List<TagRef> tags = collaboration.findTags(ticketId);
        realtime.emitToTicketStaff(ticketId, "ticket:tags-updated", tags);
        return tags;
    }

    private Ticket getAccessibleTicket(String userId, Role role, String sectorId, String ticketId) {
        ticketService.get(userId, role, sectorId, ticketId);
        return findTicket(ticketId);
    }

    private Ticket findTicket(String ticketId) {
        return tickets.findById(ticketId)
                .orElseThrow(() -> new ApplicationException("Ticket não encontrado", 404));
    }

    private void assertResponsibleOrAdmin(String userId, Role role, Ticket ticket) {
        if (role != Role.ADMIN && !userId.equals(ticket.agentId())) {
            throw new ApplicationException("Apenas o atendente responsável pode adicionar", 403);
        }
    }

    private void assertStaff(Role role) {
        if (role != Role.ADMIN && role != Role.AGENT) {
            throw new ApplicationException("Sem permissão", 403);
        }
    }

    private void assertOpen(Ticket ticket) {
        if (!OPEN_STATUSES.contains(ticket.status())) {
            throw new ApplicationException("Notas só podem ser alteradas enquanto o atendimento estiver aberto", 409);
        }
    }

    private String normalizeNote(String content) {
        if (content == null) {
            throw new ApplicationException("Dados inválidos", 400);
        }
        String normalized = content.trim();
        if (normalized.isEmpty()) {
            throw new ApplicationException("A nota não pode estar vazia", 400);
        }
        if (normalized.length() > 5000) {
            throw new ApplicationException("Dados inválidos", 400);
        }
        return normalized;
    }
}
