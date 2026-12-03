package com.chatz.domain.message;

import java.util.List;
import java.util.Optional;

public interface MessageRepository {
    List<Message> findByTicket(String ticketId);

    Optional<Message> findById(String messageId);

    Message create(String ticketId, String senderId, String content, MessageAttachment attachment);

    List<String> findUnreadIdsBySenderRole(String ticketId, String senderRole, boolean excludeRole);

    List<String> markRead(String ticketId, List<String> messageIds);

    List<String> findReadIds(String ticketId, List<String> messageIds);
}
