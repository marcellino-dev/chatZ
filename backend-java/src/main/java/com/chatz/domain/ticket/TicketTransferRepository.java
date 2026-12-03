package com.chatz.domain.ticket;

import java.util.List;
import java.util.Optional;

public interface TicketTransferRepository {
    Optional<TransferUser> findUser(String id);

    Optional<TransferSector> findSector(String id);

    TicketTransfer transferToUser(String ticketId, String fromUserId, String toUserId,
                                  String currentAgentId, String reason);

    TicketTransfer transferToSector(String ticketId, String fromUserId, String toSectorId,
                                    String currentAgentId, String reason);

    List<TicketTransfer> findByTicket(String ticketId);

    record TransferUser(String id, String role, boolean active) {
    }

    record TransferSector(String id, String name, boolean active) {
    }
}
