package com.chatz.adapter.out.persistence;

import com.chatz.domain.message.Message;
import com.chatz.domain.message.MessageAttachment;
import com.chatz.domain.message.MessageRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcMessageRepository implements MessageRepository {
    private static final String MESSAGE_SELECT = """
            SELECT m."id", m."content", m."read", m."attachment"::text AS "attachment_json",
                   m."ticketId", m."senderId", m."createdAt",
                   sender."id" AS "sender_id", sender."name" AS "sender_name",
                   sender."company" AS "sender_company", sender."role"::text AS "sender_role",
                   sender."profilePictureUrl" AS "sender_picture"
            FROM "messages" m
            JOIN "users" sender ON sender."id" = m."senderId"
            """;

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public JdbcMessageRepository(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override
    public List<Message> findByTicket(String ticketId) {
        return jdbc.query(MESSAGE_SELECT + " WHERE m.\"ticketId\" = ? ORDER BY m.\"createdAt\" ASC",
                (result, row) -> mapMessage(result), ticketId);
    }

    @Override
    public Optional<Message> findById(String messageId) {
        return jdbc.query(MESSAGE_SELECT + " WHERE m.\"id\" = ?",
                (result, row) -> mapMessage(result), messageId).stream().findFirst();
    }

    @Override
    public Message create(String ticketId, String senderId, String content, MessageAttachment attachment) {
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO "messages" ("id", "content", "ticketId", "senderId", "attachment")
                VALUES (?, ?, ?, ?, CAST(? AS jsonb))
                """, id, content, ticketId, senderId, attachment == null ? null : toJson(attachment));
        return jdbc.queryForObject(MESSAGE_SELECT + " WHERE m.\"id\" = ?",
                (result, row) -> mapMessage(result), id);
    }

    @Override
    public List<String> findUnreadIdsBySenderRole(String ticketId, String senderRole, boolean excludeRole) {
        String comparison = excludeRole ? "<>" : "=";
        return jdbc.query("""
                SELECT m."id" FROM "messages" m
                JOIN "users" sender ON sender."id" = m."senderId"
                WHERE m."ticketId" = ? AND m."read" = FALSE
                  AND sender."role"::text """ + comparison + " ?",
                (result, row) -> result.getString("id"), ticketId, senderRole);
    }

    @Override
    public List<String> markRead(String ticketId, List<String> messageIds) {
        if (messageIds.isEmpty()) {
            return List.of();
        }
        String placeholders = String.join(",", java.util.Collections.nCopies(messageIds.size(), "?"));
        List<Object> parameters = new ArrayList<>();
        parameters.add(ticketId);
        parameters.addAll(messageIds);
        return jdbc.query("""
                UPDATE "messages" SET "read" = TRUE
                WHERE "ticketId" = ? AND "read" = FALSE AND "id" IN (""" + placeholders + ") RETURNING \"id\"",
                (result, row) -> result.getString("id"), parameters.toArray());
    }

    @Override
    public List<String> findReadIds(String ticketId, List<String> messageIds) {
        if (messageIds.isEmpty()) {
            return List.of();
        }
        String placeholders = String.join(",", java.util.Collections.nCopies(messageIds.size(), "?"));
        List<Object> parameters = new ArrayList<>();
        parameters.add(ticketId);
        parameters.addAll(messageIds);
        return jdbc.query("""
                SELECT "id" FROM "messages"
                WHERE "ticketId" = ? AND "read" = TRUE AND "id" IN (""" + placeholders + ")",
                (result, row) -> result.getString("id"), parameters.toArray());
    }

    private Message mapMessage(ResultSet result) throws SQLException {
        String attachmentJson = result.getString("attachment_json");
        MessageAttachment attachment = attachmentJson == null ? null : fromJson(attachmentJson);
        Timestamp createdAt = result.getTimestamp("createdAt");
        return new Message(result.getString("id"), result.getString("content"), result.getBoolean("read"),
                attachment, result.getString("ticketId"), result.getString("senderId"),
                createdAt == null ? null : createdAt.toInstant(),
                new Message.Sender(result.getString("sender_id"), result.getString("sender_name"),
                        result.getString("sender_company"), result.getString("sender_role"),
                        result.getString("sender_picture")));
    }

    private String toJson(MessageAttachment attachment) {
        try {
            return objectMapper.writeValueAsString(attachment);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not encode message attachment", exception);
        }
    }

    private MessageAttachment fromJson(String attachment) {
        try {
            return objectMapper.readValue(attachment, MessageAttachment.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not decode stored message attachment", exception);
        }
    }
}
