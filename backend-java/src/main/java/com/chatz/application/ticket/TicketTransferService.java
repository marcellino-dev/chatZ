package com.chatz.application.ticket;

import com.chatz.application.ApplicationException;
import com.chatz.application.realtime.RealtimeEventPort;
import com.chatz.domain.auth.Role;
import com.chatz.domain.ticket.Ticket;
import com.chatz.domain.ticket.TicketTransfer;
import com.chatz.domain.ticket.TicketTransferRepository;
import com.chatz.domain.ticket.TicketView;
import com.chatz.domain.ticket.TicketStatus;
import com.chatz.domain.ticket.TicketRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class TicketTransferService {
    private final TicketTransferRepository transfers;
    private final TicketService tickets;
    private final TicketRepository ticketRepository;
    private final RealtimeEventPort realtime;

    public TicketTransferService(TicketTransferRepository transfers, TicketService tickets,
                                 TicketRepository ticketRepository, RealtimeEventPort realtime) {
        this.transfers = transfers;
        this.tickets = tickets;
        this.ticketRepository = ticketRepository;
        this.realtime = realtime;
    }

    @Transactional
    public TransferResult transfer(String userId, Role role, String sectorId, String ticketId,
                                   String toUserId, String toSectorId, String reason) {
        if ((toUserId == null || toUserId.isBlank()) == (toSectorId == null || toSectorId.isBlank())) {
            throw new ApplicationException("Informe apenas o atendente OU o setor, não os dois", 400);
        }
        if (reason != null && reason.length() > 200) {
            throw new ApplicationException("Dados inválidos", 400);
        }

        Ticket ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new ApplicationException("Ticket não encontrado", 404));
        if (role != Role.ADMIN && (role != Role.AGENT || !userId.equals(ticket.agentId()))) {
            throw new ApplicationException("Você só pode transferir tickets que você assumiu", 403);
        }
        if (ticket.status() == TicketStatus.RESOLVED || ticket.status() == TicketStatus.CLOSED) {
            throw new ApplicationException("Não é possível transferir ticket fechado", 400);
        }

        TicketTransfer transfer;
        if (toUserId != null && !toUserId.isBlank()) {
            if (toUserId.equals(userId)) {
                throw new ApplicationException("Você não pode transferir para você mesmo", 400);
            }
            TicketTransferRepository.TransferUser target = transfers.findUser(toUserId)
                    .orElseThrow(() -> new ApplicationException("Atendente não encontrado", 404));
            if (!target.active()) {
                throw new ApplicationException("Atendente inativo", 400);
            }
            if (!Role.AGENT.name().equals(target.role()) && !Role.ADMIN.name().equals(target.role())) {
                throw new ApplicationException("Destino precisa ser um atendente", 400);
            }
            transfer = transfers.transferToUser(ticketId, userId, toUserId, ticket.agentId(), reason);
        } else {
            TicketTransferRepository.TransferSector target = transfers.findSector(toSectorId)
                    .orElseThrow(() -> new ApplicationException("Setor não encontrado", 404));
            if (!target.active()) {
                throw new ApplicationException("Setor inativo", 400);
            }
            if (target.id().equals(ticket.sectorId())) {
                throw new ApplicationException("O ticket já está nesse setor", 400);
            }
            transfer = transfers.transferToSector(ticketId, userId, toSectorId, ticket.agentId(), reason);
        }

        TicketView updated = ticketRepository.findView(ticketId, true, false)
                .orElseThrow(() -> new ApplicationException("Ticket não encontrado", 404));
        realtime.removeUnauthorizedTicketRoomMembers(ticketId);
        if (toUserId != null && !toUserId.isBlank()) {
            java.util.Map<String, Object> notification = new java.util.LinkedHashMap<>();
            notification.put("ticket", updated);
            notification.put("from", java.util.Map.of("id", userId));
            if (reason != null) {
                notification.put("reason", reason);
            }
            realtime.emitToUser(toUserId, "ticket:transferred", notification);
            realtime.emitToSector(ticket.sectorId(), "ticket:updated", java.util.Map.of("id", ticketId));
        } else {
            realtime.emitToSector(ticket.sectorId(), "ticket:transferred",
                    java.util.Map.of("ticket", java.util.Map.of("id", ticketId), "fromSectorId", ticket.sectorId()));
            realtime.emitToSector(toSectorId, "ticket:new", java.util.Map.of("id", ticketId));
        }
        realtime.emitToTicket(ticketId, "ticket:updated", updated);
        return new TransferResult(updated, transfer);
    }

    public List<TicketTransfer> history(String userId, Role role, String sectorId, String ticketId) {
        tickets.get(userId, role, sectorId, ticketId);
        return transfers.findByTicket(ticketId);
    }

    public record TransferResult(TicketView ticket, TicketTransfer transfer) {
    }
}
