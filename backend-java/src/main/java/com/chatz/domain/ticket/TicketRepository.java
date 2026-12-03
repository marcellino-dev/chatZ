package com.chatz.domain.ticket;

import com.chatz.domain.auth.Role;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface TicketRepository {
    Ticket create(String subject, TicketPriority priority, String sectorId, String clientId);

    Optional<Ticket> findById(String id);

    Optional<Ticket> findConversationTicket(String phone, String clientId);

    List<Ticket> findActiveTickets(String clientId);

    Ticket createDirectConversation(String subject, String sectorId, String clientId, String agentId);

    Ticket createIncomingConversation(String subject, String sectorId, String clientId,
                                      String requestedAgentId, boolean requestedAnyAgent);

    void upsertConversation(String phone, String sectorId, String ticketId);

    Optional<TicketView> findView(String id, boolean includeTags, boolean includeMessageCount);

    List<TicketView> findViews(TicketFilter filter);

    List<TicketHistoryView> findHistoryViews(TicketHistoryFilter filter);

    int claimForAgent(String ticketId, String agentId, String sectorId, String requestedAgentId);

    void assignByAdmin(String ticketId, String newAgentId);

    Ticket updateStatus(String ticketId, TicketStatus status, Instant closedAt);

    Ticket updatePriority(String ticketId, TicketPriority priority);

    boolean isParticipant(String ticketId, String userId);

    List<String> findStaffUserIds(String ticketId);

    record TicketFilter(
            String userId,
            Role role,
            String sectorId,
            TicketStatus status,
            TicketPriority priority,
            String filterSectorId,
            boolean mine
    ) {
    }

    record TicketHistoryFilter(String userId, Role role, String agentId, String query) {
    }
}
