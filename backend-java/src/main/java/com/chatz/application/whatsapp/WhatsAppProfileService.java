package com.chatz.application.whatsapp;

import com.chatz.application.message.DeliveryException;
import com.chatz.application.realtime.RealtimeEventPort;
import com.chatz.domain.ticket.TicketRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

@Service
public class WhatsAppProfileService {
    private static final Logger LOGGER = LoggerFactory.getLogger(WhatsAppProfileService.class);
    private static final Duration REFRESH_INTERVAL = Duration.ofHours(24);
    private final WhatsAppProfileRepository profiles;
    private final WhatsAppProfilePort whatsapp;
    private final TicketRepository tickets;
    private final RealtimeEventPort realtime;
    private final Clock clock;

    public WhatsAppProfileService(WhatsAppProfileRepository profiles, WhatsAppProfilePort whatsapp,
                                  TicketRepository tickets, RealtimeEventPort realtime, Clock clock) {
        this.profiles = profiles;
        this.whatsapp = whatsapp;
        this.tickets = tickets;
        this.realtime = realtime;
        this.clock = clock;
    }

    public void refresh(String phone) {
        Instant now = Instant.now(clock);
        if (!profiles.refreshDue(phone, now.minus(REFRESH_INTERVAL))) {
            return;
        }
        try {
            String pictureUrl = whatsapp.fetchProfilePictureUrl(phone).orElse(null);
            var activeTickets = profiles.updateClientsAndFindOpenTickets(phone, pictureUrl, now);
            if (pictureUrl == null) {
                return;
            }
            for (WhatsAppProfileRepository.ProfileTicket ticket : activeTickets) {
                realtime.emitToSector(ticket.sectorId(), "ticket:updated",
                        java.util.Map.of("id", ticket.id()));
                tickets.findView(ticket.id(), false, false)
                        .ifPresent(view -> realtime.emitToTicket(ticket.id(), "ticket:updated", view));
            }
        } catch (DeliveryException exception) {
            LOGGER.warn("Could not refresh WhatsApp profile picture for number {}", phone, exception);
        }
    }
}
