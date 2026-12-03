package com.chatz.adapter.in.web;

import com.chatz.application.bot.BotService;
import com.chatz.application.bot.WhatsAppIncomingMediaPort;
import com.chatz.application.performance.TicketRatingService;
import com.chatz.application.whatsapp.WhatsAppProfileService;
import com.chatz.domain.message.MessageAttachment;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/whatsapp/webhook")
public class WhatsAppController {
    private final BotService bot;
    private final WhatsAppIncomingMediaPort incomingMedia;
    private final TicketRatingService ticketRatings;
    private final WhatsAppProfileService profile;
    private final ObjectMapper objectMapper;

    public WhatsAppController(BotService bot, WhatsAppIncomingMediaPort incomingMedia,
                              TicketRatingService ticketRatings, WhatsAppProfileService profile,
                              ObjectMapper objectMapper) {
        this.bot = bot;
        this.incomingMedia = incomingMedia;
        this.ticketRatings = ticketRatings;
        this.profile = profile;
        this.objectMapper = objectMapper;
    }

    @GetMapping
    public Map<String, String> verify() {
        return Map.of("status", "ok", "message", "chatZ WhatsApp webhook ready", "timestamp", Instant.now().toString());
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> receive(@RequestBody JsonNode body) {
        if (!"messages.upsert".equals(body.path("event").asText())) {
            return ResponseEntity.ok(result("ignored", true));
        }
        JsonNode data = body.path("data");
        if (data.path("key").path("fromMe").asBoolean(false)) {
            return ResponseEntity.ok(result("fromMe", true));
        }
        String remoteJid = data.path("key").path("remoteJid").asText("");
        if (remoteJid.isBlank()) {
            return ResponseEntity.ok(result("noContent", true));
        }
        String phone = remoteJid.split("@", 2)[0].replaceAll("\\D", "");
        String messageType = data.path("messageType").asText("conversation");
        JsonNode message = data.path("message");
        String content = text(message, messageType);
        MessageAttachment attachment = null;
        if (!"conversation".equals(messageType)) {
            Map<String, Object> mediaData = objectMapper.convertValue(data, objectMapper.getTypeFactory()
                    .constructMapType(LinkedHashMap.class, String.class, Object.class));
            Optional<MessageAttachment> downloaded = incomingMedia.download(messageType, mediaData);
            if (downloaded.isEmpty()) {
                return ResponseEntity.ok(result("mediaFailed", true));
            }
            attachment = downloaded.get();
        }
        if (content.isBlank() && attachment == null) {
            return ResponseEntity.ok(result("empty", true));
        }
        if (!content.isBlank()) {
            Optional<String> ratingReply = ticketRatings.captureAndReply(phone, content);
            if (ratingReply.isPresent()) {
                return ResponseEntity.ok(result("rating", true));
            }
        }
        bot.prepareIncomingClient(phone);
        profile.refresh(phone);
        BotService.BotReply reply = bot.process(phone, content, attachment);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("ok", true);
        if (reply.ticketId() != null) {
            response.put("ticketId", reply.ticketId());
        }
        return ResponseEntity.ok(response);
    }

    private String text(JsonNode message, String messageType) {
        if ("conversation".equals(messageType)) {
            String content = message.path("conversation").asText("");
            return content.isBlank() ? message.path("extendedTextMessage").path("text").asText("") : content;
        }
        for (String type : new String[]{"imageMessage", "videoMessage", "documentMessage"}) {
            String caption = message.path(type).path("caption").asText("");
            if (!caption.isBlank()) {
                return caption;
            }
        }
        return "";
    }

    private Map<String, Object> result(String reason, boolean value) {
        return Map.of("ok", true, reason, value);
    }
}
