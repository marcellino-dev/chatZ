package com.chatz.application.performance;

import com.chatz.application.bot.WhatsAppTextPort;
import com.chatz.domain.performance.TicketRatingRepository;
import com.chatz.domain.performance.TicketRatingRepository.RatingRequest;
import com.chatz.domain.performance.TicketRatingRepository.TicketRating;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TicketRatingServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-03T12:00:00Z");
    private final TicketRatingRepository ratings = mock(TicketRatingRepository.class);
    private final WhatsAppTextPort whatsapp = mock(WhatsAppTextPort.class);
    private final TicketRatingService service = new TicketRatingService(ratings, whatsapp,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void capturesSinglePendingScoreAndRepliesToWhatsApp() {
        when(ratings.findPendingByPhone("5511999999999"))
                .thenReturn(List.of(new TicketRating("rating-1", "AB12CD34", null, "5511999999999")));
        when(ratings.recordScore("rating-1", 5, NOW)).thenReturn(true);

        Optional<String> reply = service.captureAndReply("55 (11) 99999-9999", "5");

        assertEquals("Obrigado por avaliar nosso atendimento! Agradecemos pelo contato e estamos à disposição.",
                reply.orElseThrow());
        verify(ratings).recordScore("rating-1", 5, NOW);
        verify(whatsapp).sendText(eq("55 (11) 99999-9999"), eq(reply.orElseThrow()));
    }

    @Test
    void asksForProtocolWhenSeveralRatingsArePending() {
        when(ratings.findPendingByPhone("5511999999999")).thenReturn(List.of(
                new TicketRating("rating-1", "AB12CD34", null, "5511999999999"),
                new TicketRating("rating-2", "EF56AB78", null, "5511999999999")));

        Optional<String> reply = service.captureAndReply("5511999999999", "4");

        assertEquals(true, reply.orElseThrow().contains("#AB12CD34 5"));
        verify(ratings, never()).recordScore(anyString(), anyInt(), any(Instant.class));
        verify(whatsapp).sendText("5511999999999", reply.orElseThrow());
    }

    @Test
    void requestsRatingOnlyForAssignedWhatsAppTickets() {
        when(ratings.findRequest("ticket-1"))
                .thenReturn(Optional.of(new RatingRequest("ticket-1", "agent-1", "WHATSAPP", "5511999999999")));
        when(ratings.createPending(eq("ticket-1"), eq("agent-1"),
                argThat(protocol -> protocol.matches("[A-F0-9]{8}")), eq(NOW))).thenReturn(true);

        service.request("ticket-1", NOW);

        verify(whatsapp).sendText(eq("5511999999999"),
                argThat(message -> message.matches("(?s).*#[A-F0-9]{8} 5$")));
    }
}
