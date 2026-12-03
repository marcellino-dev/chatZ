package com.chatz.adapter.out.persistence;

import com.chatz.domain.followup.FollowUp;
import com.chatz.domain.followup.FollowUpRepository;
import com.chatz.domain.followup.FollowUpView;
import com.chatz.domain.ticket.Ticket;
import com.chatz.domain.ticket.TicketChannel;
import com.chatz.domain.ticket.TicketPriority;
import com.chatz.domain.ticket.TicketStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class JdbcFollowUpRepository implements FollowUpRepository {
    private static final String VIEW_SELECT = """
            SELECT f."id" AS "followup_id", f."ticketId" AS "followup_ticket_id",
                   f."creatorId", f."scheduledAt", f."note", f."createdAt" AS "followup_created_at",
                   f."updatedAt" AS "followup_updated_at", f."completedAt", f."cancelledAt",
                   t."id" AS "ticket_id", t."subject", t."status"::text AS "ticket_status",
                   t."priority"::text AS "ticket_priority", t."channel"::text AS "ticket_channel",
                   t."sectorId", t."clientId", t."requestedAgentId", t."requestedAnyAgent", t."agentId",
                   t."createdAt" AS "ticket_created_at", t."updatedAt" AS "ticket_updated_at",
                   t."closedAt", c."name" AS "client_name", c."phone" AS "client_phone",
                   c."profilePictureUrl" AS "client_picture", a."name" AS "agent_name",
                   EXISTS (SELECT 1 FROM "ticket_participants" p
                           WHERE p."ticketId" = t."id" AND p."userId" = ?) AS "participant"
            FROM "follow_ups" f
            JOIN "tickets" t ON t."id" = f."ticketId"
            JOIN "users" c ON c."id" = t."clientId"
            LEFT JOIN "users" a ON a."id" = t."agentId"
            """;

    private final JdbcTemplate jdbc;

    public JdbcFollowUpRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<FollowUpView> findByCreator(String creatorId, String ticketId,
                                             boolean includeClosed, String userId) {
        StringBuilder sql = new StringBuilder(VIEW_SELECT + " WHERE f.\"creatorId\" = ?");
        List<Object> parameters = new ArrayList<>();
        parameters.add(userId);
        parameters.add(creatorId);
        if (ticketId != null) {
            sql.append(" AND f.\"ticketId\" = ?");
            parameters.add(ticketId);
        }
        if (!includeClosed) {
            sql.append(" AND f.\"completedAt\" IS NULL AND f.\"cancelledAt\" IS NULL");
        }
        sql.append(" ORDER BY f.\"scheduledAt\" ASC, f.\"createdAt\" ASC");
        return jdbc.query(sql.toString(), (result, row) -> mapView(result), parameters.toArray());
    }

    @Override
    public Optional<FollowUp> findById(String id) {
        return jdbc.query("""
                SELECT "id", "ticketId", "creatorId", "scheduledAt", "note",
                       "createdAt", "updatedAt", "completedAt", "cancelledAt"
                FROM "follow_ups" WHERE "id" = ?
                """, (result, row) -> mapFollowUp(result), id).stream().findFirst();
    }

    @Override
    public Optional<FollowUpView> findView(String id, String userId) {
        return jdbc.query(VIEW_SELECT + " WHERE f.\"id\" = ?",
                (result, row) -> mapView(result), userId, id).stream().findFirst();
    }

    @Override
    public long countOverdue(String creatorId, Instant now) {
        Long count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM "follow_ups"
                WHERE "creatorId" = ? AND "completedAt" IS NULL AND "cancelledAt" IS NULL
                  AND "scheduledAt" <= ?
                """, Long.class, creatorId, Timestamp.from(now));
        return count == null ? 0 : count;
    }

    @Override
    public FollowUp create(String ticketId, String creatorId, Instant scheduledAt, String note) {
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO "follow_ups" ("id", "ticketId", "creatorId", "scheduledAt", "note", "updatedAt")
                VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                """, id, ticketId, creatorId, Timestamp.from(scheduledAt), note);
        return findById(id).orElseThrow(() -> new IllegalStateException("Follow-up was not persisted"));
    }

    @Override
    public int update(String id, String creatorId, Instant scheduledAt, boolean scheduledAtProvided,
                      String note, boolean noteProvided) {
        List<String> assignments = new ArrayList<>();
        List<Object> parameters = new ArrayList<>();
        if (scheduledAtProvided) {
            assignments.add("\"scheduledAt\" = ?");
            parameters.add(Timestamp.from(scheduledAt));
        }
        if (noteProvided) {
            assignments.add("\"note\" = ?");
            parameters.add(note);
        }
        assignments.add("\"updatedAt\" = CURRENT_TIMESTAMP");
        parameters.add(id);
        parameters.add(creatorId);
        return jdbc.update("UPDATE \"follow_ups\" SET " + String.join(", ", assignments)
                + " WHERE \"id\" = ? AND \"creatorId\" = ? AND \"completedAt\" IS NULL AND \"cancelledAt\" IS NULL",
                parameters.toArray());
    }

    @Override
    public int complete(String id, String creatorId, Instant completedAt) {
        return jdbc.update("""
                UPDATE "follow_ups" SET "completedAt" = ?, "updatedAt" = CURRENT_TIMESTAMP
                WHERE "id" = ? AND "creatorId" = ? AND "completedAt" IS NULL AND "cancelledAt" IS NULL
                """, Timestamp.from(completedAt), id, creatorId);
    }

    @Override
    public int cancel(String id, String creatorId, Instant cancelledAt) {
        return jdbc.update("""
                UPDATE "follow_ups" SET "cancelledAt" = ?, "updatedAt" = CURRENT_TIMESTAMP
                WHERE "id" = ? AND "creatorId" = ? AND "completedAt" IS NULL AND "cancelledAt" IS NULL
                """, Timestamp.from(cancelledAt), id, creatorId);
    }

    private FollowUpView mapView(ResultSet result) throws SQLException {
        Ticket ticket = new Ticket(result.getString("ticket_id"), result.getString("subject"),
                TicketStatus.valueOf(result.getString("ticket_status")),
                TicketPriority.valueOf(result.getString("ticket_priority")),
                TicketChannel.valueOf(result.getString("ticket_channel")), result.getString("sectorId"),
                result.getString("clientId"), result.getString("requestedAgentId"),
                result.getBoolean("requestedAnyAgent"), result.getString("agentId"),
                instant(result.getTimestamp("ticket_created_at")), instant(result.getTimestamp("ticket_updated_at")),
                instant(result.getTimestamp("closedAt")));
        FollowUp followUp = new FollowUp(result.getString("followup_id"),
                result.getString("followup_ticket_id"), result.getString("creatorId"),
                instant(result.getTimestamp("scheduledAt")), result.getString("note"),
                instant(result.getTimestamp("followup_created_at")),
                instant(result.getTimestamp("followup_updated_at")),
                instant(result.getTimestamp("completedAt")), instant(result.getTimestamp("cancelledAt")));
        return new FollowUpView(followUp, ticket, result.getString("client_name"),
                result.getString("client_phone"), result.getString("client_picture"),
                result.getString("agent_name"), result.getBoolean("participant"), false);
    }

    private FollowUp mapFollowUp(ResultSet result) throws SQLException {
        return new FollowUp(result.getString("id"), result.getString("ticketId"),
                result.getString("creatorId"), instant(result.getTimestamp("scheduledAt")),
                result.getString("note"), instant(result.getTimestamp("createdAt")),
                instant(result.getTimestamp("updatedAt")), instant(result.getTimestamp("completedAt")),
                instant(result.getTimestamp("cancelledAt")));
    }

    private Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }
}
