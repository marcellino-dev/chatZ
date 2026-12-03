package com.chatz.adapter.in.web;

import com.chatz.application.bot.BotService;
import com.chatz.application.bot.WhatsAppIncomingMediaPort;
import com.chatz.application.performance.TicketRatingService;
import com.chatz.application.whatsapp.WhatsAppProfileService;
import com.chatz.domain.message.MessageAttachment;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WhatsAppControllerTest {
    private final BotService bot = mock(BotService.class);
    private final WhatsAppIncomingMediaPort incomingMedia = mock(WhatsAppIncomingMediaPort.class);
    private final TicketRatingService ticketRatings = mock(TicketRatingService.class);
    private final WhatsAppProfileService profile = mock(WhatsAppProfileService.class);
    private final WhatsAppController controller =
            new WhatsAppController(bot, incomingMedia, ticketRatings, profile, new ObjectMapper());

    @Test
    void processesTextUpsertAndIgnoresMessagesSentByThisInstance() throws Exception {
        when(bot.process("5511999999999", "Oi", null)).thenReturn(new BotService.BotReply("menu", null));
        var response = controller.receive(new ObjectMapper().readTree("""
                {"event":"messages.upsert","data":{"key":{"remoteJid":"5511999999999@s.whatsapp.net","fromMe":false},
                "messageType":"conversation","message":{"conversation":"Oi"}}}
                """));

        assertEquals(200, response.getStatusCode().value());
        assertEquals(true, response.getBody().get("ok"));
        verify(bot).prepareIncomingClient("5511999999999");
        verify(bot).process("5511999999999", "Oi", null);

        controller.receive(new ObjectMapper().readTree("""
                {"event":"messages.upsert","data":{"key":{"remoteJid":"5511999999999@s.whatsapp.net","fromMe":true}}}
                """));
        verify(bot, times(1)).process(eq("5511999999999"), any(), any());
    }

    @Test
    void downloadsAndProcessesIncomingMedia() throws Exception {
        MessageAttachment attachment = new MessageAttachment("/uploads/file.jpg", "file.jpg", "imagem.jpg",
                "image/jpeg", 10, "image", false);
        when(incomingMedia.download(eq("imageMessage"), any())).thenReturn(Optional.of(attachment));
        when(bot.process("5511999999999", "legenda", attachment))
                .thenReturn(new BotService.BotReply("", "ticket-1"));

        var response = controller.receive(new ObjectMapper().readTree("""
                {"event":"messages.upsert","data":{"key":{"remoteJid":"5511999999999@s.whatsapp.net"},
                "messageType":"imageMessage","message":{"imageMessage":{"caption":"legenda"}}}}
                """));

        assertEquals(200, response.getStatusCode().value());
        verify(bot).process("5511999999999", "legenda", attachment);
    }

    @Test
    void consumesRatingReplyInsteadOfSendingItIntoBotMenu() throws Exception {
        when(ticketRatings.captureAndReply("5511999999999", "5")).thenReturn(Optional.of("Obrigado!"));

        var response = controller.receive(new ObjectMapper().readTree("""
                {"event":"messages.upsert","data":{"key":{"remoteJid":"5511999999999@s.whatsapp.net"},
                "messageType":"conversation","message":{"conversation":"5"}}}
                """));

        assertEquals(true, response.getBody().get("rating"));
        verify(bot, never()).process("5511999999999", "5", null);
    }
}
