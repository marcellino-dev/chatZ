package com.chatz.application.bot;

import com.chatz.domain.message.MessageAttachment;

import java.util.Map;
import java.util.Optional;

public interface WhatsAppIncomingMediaPort {
    Optional<MessageAttachment> download(String messageType, Map<String, Object> messageData);
}
