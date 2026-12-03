package com.chatz.application.whatsapp;

import java.time.Instant;
import java.util.List;

public interface WhatsAppProfileRepository {
    boolean refreshDue(String phone, Instant cutoff);

    List<ProfileTicket> updateClientsAndFindOpenTickets(String phone, String pictureUrl, Instant updatedAt);

    record ProfileTicket(String id, String sectorId) {
    }
}
