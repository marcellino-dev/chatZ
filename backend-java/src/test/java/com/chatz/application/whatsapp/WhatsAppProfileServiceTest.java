package com.chatz.application.whatsapp;

import com.chatz.application.realtime.RealtimeEventPort;
import com.chatz.domain.ticket.TicketRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WhatsAppProfileServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-03T12:00:00Z");
    private final WhatsAppProfileRepository profiles = mock(WhatsAppProfileRepository.class);
    private final WhatsAppProfilePort whatsapp = mock(WhatsAppProfilePort.class);
    private final TicketRepository tickets = mock(TicketRepository.class);
    private final RealtimeEventPort realtime = mock(RealtimeEventPort.class);
    private final WhatsAppProfileService service = new WhatsAppProfileService(profiles, whatsapp, tickets, realtime,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void doesNotCallEvolutionWhenProfileWasRecentlyRefreshed() {
        when(profiles.refreshDue("5511999999999", NOW.minusSeconds(24 * 60 * 60))).thenReturn(false);

        service.refresh("5511999999999");

        verify(whatsapp, never()).fetchProfilePictureUrl("5511999999999");
    }

    @Test
    void refreshesProfileAndNotifiesActiveTicketRooms() {
        when(profiles.refreshDue("5511999999999", NOW.minusSeconds(24 * 60 * 60))).thenReturn(true);
        when(whatsapp.fetchProfilePictureUrl("5511999999999"))
                .thenReturn(Optional.of("https://cdn.example/profile.jpg"));
        when(profiles.updateClientsAndFindOpenTickets("5511999999999", "https://cdn.example/profile.jpg", NOW))
                .thenReturn(List.of(new WhatsAppProfileRepository.ProfileTicket("ticket-1", "sector-1")));
        when(tickets.findView("ticket-1", false, false)).thenReturn(Optional.empty());

        service.refresh("5511999999999");

        verify(realtime).emitToSector("sector-1", "ticket:updated", java.util.Map.of("id", "ticket-1"));
    }
}
