package com.chatz.application.realtime;

public interface RealtimeEventPort {
    boolean isUserConnected(String userId);

    void emitToSector(String sectorId, String event, Object data);

    void emitToUser(String userId, String event, Object data);

    void emitToTicket(String ticketId, String event, Object data);

    void emitToTicketStaff(String ticketId, String event, Object data);

    void removeUnauthorizedTicketRoomMembers(String ticketId);
}
