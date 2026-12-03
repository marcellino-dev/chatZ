package com.chatz.adapter.in.web;

import com.chatz.adapter.in.security.UserPrincipal;
import com.chatz.application.ApplicationException;
import com.chatz.application.message.MessageService;
import com.chatz.domain.message.Message;
import com.chatz.domain.message.MessageAttachment;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/tickets/{ticketId}/messages")
public class MessageController {
    private final MessageService messages;

    public MessageController(MessageService messages) {
        this.messages = messages;
    }

    @GetMapping
    public List<Message> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String ticketId
    ) {
        return messages.list(principal.id(), principal.role(), principal.sectorId(), ticketId);
    }

    @PostMapping("/read")
    public MessageService.ReadResult markRead(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String ticketId
    ) {
        return messages.markRead(principal.id(), principal.role(), principal.sectorId(), ticketId);
    }

    @PostMapping
    public ResponseEntity<SentMessageResponse> send(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable String ticketId,
            @RequestBody SendMessageRequest request
    ) {
        String content = textValue(request.content(), true);
        MessageAttachment attachment = attachment(request.attachment());
        MessageService.SendResult result = messages.send(principal.id(), principal.role(), principal.sectorId(),
                ticketId, content == null ? "" : content, attachment);
        return ResponseEntity.status(HttpStatus.CREATED).body(SentMessageResponse.from(result));
    }

    public record SendMessageRequest(JsonNode content, JsonNode attachment) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SentMessageResponse(
            String id,
            String content,
            boolean read,
            MessageAttachment attachment,
            String ticketId,
            String senderId,
            java.time.Instant createdAt,
            Message.Sender sender,
            String deliveryWarning
    ) {
        static SentMessageResponse from(MessageService.SendResult result) {
            Message message = result.message();
            return new SentMessageResponse(message.id(), message.content(), message.read(), message.attachment(),
                    message.ticketId(), message.senderId(), message.createdAt(), message.sender(),
                    result.deliveryWarning());
        }
    }

    private static String textValue(JsonNode value, boolean optional) {
        if (value == null && optional) {
            return null;
        }
        if (value == null || !value.isTextual()) {
            throw new ApplicationException("Dados inválidos", 400);
        }
        return value.textValue();
    }

    private static MessageAttachment attachment(JsonNode value) {
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isObject()) {
            throw new ApplicationException("Dados inválidos", 400);
        }
        JsonNode size = value.get("size");
        JsonNode sticker = value.get("sticker");
        if (size == null || !size.isNumber() || sticker != null && !sticker.isBoolean()) {
            throw new ApplicationException("Dados inválidos", 400);
        }
        return new MessageAttachment(
                textValue(value.get("url"), false),
                textValue(value.get("filename"), false),
                textValue(value.get("originalName"), false),
                textValue(value.get("mimetype"), false),
                size.doubleValue(),
                textValue(value.get("type"), false),
                sticker == null ? null : sticker.booleanValue()
        );
    }
}
