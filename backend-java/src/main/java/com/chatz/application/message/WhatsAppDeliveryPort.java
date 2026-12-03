package com.chatz.application.message;

import com.chatz.domain.message.MessageAttachment;

public interface WhatsAppDeliveryPort {
    void deliver(String phone, String senderName, String content, MessageAttachment attachment);
}
